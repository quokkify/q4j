package dev.quokkify.arch;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import dev.quokkify.archgate.api.ArchitectureRule;
import dev.quokkify.archgate.api.Scope;
import dev.quokkify.archgate.api.Severity;
import dev.quokkify.archgate.api.UnableToVerifyError;
import dev.quokkify.archgate.context.javaparser.JavaParserContext;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.PackageDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.IntegerLiteralExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;

/**
 * Verifies that API tests pass HTTP status codes as {@code org.apache.hc.core5.http.HttpStatus} constants, such as
 * {@code HttpStatus.SC_OK}, never as number literals such as {@code 200}.
 *
 * <p>The compiler inlines {@code static final int} constants, so the bytecode of {@code HttpStatus.SC_OK} and
 * {@code 200} is identical. The rule therefore reads the test sources through the JavaParser backend.
 *
 * <p>An API test is a test source whose package has a segment named after the marker, for example
 * {@code com.example.test.api}, or a class or method whose TestNG {@code @Test(groups = ...)} contains the marker
 * as a string literal. The marker is {@code api} by default; set {@value #MARKER_PROPERTY} or the
 * {@value #MARKER_VARIABLE} environment variable, or subclass the rule with {@link #HttpStatusConstantRule(String)},
 * to change it. In an API test, a call to a method whose name ends in {@code Status} or {@code StatusCode}, such as
 * {@code verifyResponseStatusCode}, must not take an integer literal between 100 and 599 as a direct argument.
 *
 * <p>Register the rule in {@code META-INF/services/dev.quokkify.archgate.api.ArchitectureRule} of a module whose
 * tests use the REST Assured integration; its test runtime classpath then holds
 * {@code org.apache.hc.core5.http.HttpStatus}.
 *
 * <p>For one release the rule also logs a warning for each API test that still imports the Apache HttpClient 4
 * class {@code org.apache.http.HttpStatus}. Such an import is not a violation.
 */
public class HttpStatusConstantRule implements ArchitectureRule<JavaParserContext> {

  /**
   * System property naming the API test marker, a package segment or TestNG group.
   */
  static final String MARKER_PROPERTY = "archgate.api.package";

  /**
   * Environment variable naming the API test marker, read when the system property is unset.
   */
  static final String MARKER_VARIABLE = "ARCHGATE_API_PACKAGE";

  private static final String DEFAULT_MARKER = "api";
  private static final String HTTP_STATUS = "org.apache.hc.core5.http.HttpStatus";
  // Temporary: the deprecation notice below is removed together with the httpcore 4 dependency of Q4J.
  private static final String DEPRECATED_HTTP_STATUS = "org.apache.http.HttpStatus";
  private static final System.Logger LOG = System.getLogger(HttpStatusConstantRule.class.getName());
  private static final Pattern STATUS_METHOD = Pattern.compile("(?i).*status(code)?");
  private static final String TEST_ANNOTATION = "Test";
  private static final String GROUPS = "groups";
  private static final int LOWEST_STATUS = 100;
  private static final int HIGHEST_STATUS = 599;
  private static final String EXPECTED_CONTRACT = """
      API tests pass HTTP status codes as org.apache.hc.core5.http.HttpStatus constants, such as HttpStatus.SC_OK, never as \
      number literals: the constant names the expected outcome. Replace each literal with the constant shown.""";

  private final String marker;

  /**
   * Creates the rule with the marker from {@value #MARKER_PROPERTY}, {@value #MARKER_VARIABLE}, or {@code api}.
   */
  public HttpStatusConstantRule() {
    this(configuredMarker());
  }

  /**
   * Creates the rule with a fixed marker; a subclass with a public no-arg constructor registers another marker.
   *
   * @param marker the package segment or TestNG group that marks API tests
   */
  protected HttpStatusConstantRule(String marker) {
    this.marker = Objects.requireNonNull(marker, "marker");
  }

  @Override
  public String name() {
    return "HTTP statuses use HttpStatus constants";
  }

  @Override
  public Severity severity() {
    return Severity.ERROR;
  }

  @Override
  public Set<Scope> scopes() {
    return EnumSet.of(Scope.TEST);
  }

  @Override
  public Class<JavaParserContext> contextType() {
    return JavaParserContext.class;
  }

  @Override
  public void verify(JavaParserContext context) {
    List<CompilationUnit> units = context.compilationUnits(Scope.TEST);
    List<Node> apiTests = units.stream().flatMap(this::apiTestsOf).toList();
    if (apiTests.isEmpty()) {
      throw new UnableToVerifyError("""
          No test source lies in a package segment '%s' or declares @Test(groups = "%s"), so no API test was \
          verified. Set -D%s or %s to the marker of this project's API tests.\
          """.formatted(marker, marker, MARKER_PROPERTY, MARKER_VARIABLE));
    }
    deprecatedImports(context, apiTests).forEach(notice -> LOG.log(System.Logger.Level.WARNING, notice));
    Map<Integer, String> constants = constants();
    List<String> violations = apiTests.stream()
        .flatMap(scope -> scope.findAll(MethodCallExpr.class).stream())
        .filter(call -> STATUS_METHOD.matcher(call.getNameAsString()).matches())
        .flatMap(call -> call.getArguments().stream()
            .filter(IntegerLiteralExpr.class::isInstance)
            .map(IntegerLiteralExpr.class::cast)
            .filter(HttpStatusConstantRule::isStatusCode)
            .map(literal -> Finding.of(context, call, literal)))
        .distinct()
        .sorted(Comparator.comparing(Finding::path).thenComparingInt(Finding::line).thenComparing(Finding::method))
        .map(finding -> finding.describe(constants))
        .toList();
    checkViolations(EXPECTED_CONTRACT, violations);
  }

  /**
   * Lists the API tests that still import the Apache HttpClient 4 {@code HttpStatus}, one message per import.
   * Temporary: removed together with the httpcore 4 dependency of Q4J.
   */
  List<String> deprecatedImports(JavaParserContext context) {
    List<Node> apiTests = context.compilationUnits(Scope.TEST).stream().flatMap(this::apiTestsOf).toList();
    return deprecatedImports(context, apiTests);
  }

  private static List<String> deprecatedImports(JavaParserContext context, List<Node> apiTests) {
    return apiTests.stream()
        .flatMap(apiTest -> apiTest.findCompilationUnit().stream())
        .distinct()
        .flatMap(unit -> unit.getImports().stream()
            .filter(HttpStatusConstantRule::importsDeprecatedHttpStatus)
            .map(declaration -> Map.entry(context.relativePath(unit),
                declaration.getBegin().map(position -> position.line).orElse(0))))
        .sorted(Map.Entry.<String, Integer>comparingByKey().thenComparing(Map.Entry.comparingByValue()))
        .map(found -> "%s line %d: imports %s; replace with %s. Q4J drops its httpcore 4 dependency in the next release."
            .formatted(found.getKey(), found.getValue(), DEPRECATED_HTTP_STATUS, HTTP_STATUS))
        .toList();
  }

  private static boolean importsDeprecatedHttpStatus(ImportDeclaration declaration) {
    String name = declaration.getNameAsString();
    if (declaration.isStatic()) {
      return name.equals(DEPRECATED_HTTP_STATUS) || name.startsWith(DEPRECATED_HTTP_STATUS + ".");
    }
    return !declaration.isAsterisk() && name.equals(DEPRECATED_HTTP_STATUS);
  }

  private Stream<Node> apiTestsOf(CompilationUnit unit) {
    boolean inApiPackage = unit.getPackageDeclaration()
        .map(PackageDeclaration::getNameAsString)
        .map(name -> Arrays.asList(name.split("\\.")).contains(marker))
        .orElse(false);
    if (inApiPackage) {
      return Stream.of(unit);
    }
    Stream<Node> classes = unit.findAll(ClassOrInterfaceDeclaration.class).stream()
        .filter(this::isMarked)
        .map(Node.class::cast);
    Stream<Node> methods = unit.findAll(MethodDeclaration.class).stream()
        .filter(this::isMarked)
        .filter(method -> method.findAncestor(ClassOrInterfaceDeclaration.class).filter(this::isMarked).isEmpty())
        .map(Node.class::cast);
    return Stream.concat(classes, methods);
  }

  private boolean isMarked(NodeWithAnnotations<?> declaration) {
    return declaration.getAnnotations().stream().anyMatch(this::marksApiTest);
  }

  private boolean marksApiTest(AnnotationExpr annotation) {
    if (!(annotation instanceof NormalAnnotationExpr test)
        || !annotation.getName().getIdentifier().equals(TEST_ANNOTATION)) {
      return false;
    }
    return test.getPairs().stream()
        .filter(pair -> pair.getNameAsString().equals(GROUPS))
        .flatMap(pair -> pair.getValue().findAll(StringLiteralExpr.class).stream())
        .anyMatch(group -> group.asString().equals(marker));
  }

  private static boolean isStatusCode(IntegerLiteralExpr literal) {
    long code = literal.asNumber().longValue();
    return code >= LOWEST_STATUS && code <= HIGHEST_STATUS;
  }

  /**
   * Reads the constants reflectively, so a test classpath without httpcore5 fails as a run that cannot verify
   * rather than as an error loading the rule. The alphabetically first name wins when two share a value.
   */
  private static Map<Integer, String> constants() {
    return constants(HttpStatusConstantRule.class.getClassLoader());
  }

  /**
   * Reads the constants through the given class loader. Temporary: for one release a classpath that holds only the
   * Apache HttpClient 4 class, which has the same constant names, is still verified; the fallback is removed
   * together with the httpcore 4 dependency of Q4J.
   */
  static Map<Integer, String> constants(ClassLoader loader) {
    Class<?> httpStatus;
    try {
      httpStatus = Class.forName(HTTP_STATUS, false, loader);
    } catch (ClassNotFoundException | LinkageError missing) {
      try {
        httpStatus = Class.forName(DEPRECATED_HTTP_STATUS, false, loader);
      } catch (ClassNotFoundException | LinkageError alsoMissing) {
        throw new UnableToVerifyError(
            "%s is not on the test runtime classpath, so status literals cannot be mapped to constants."
                .formatted(HTTP_STATUS),
            missing);
      }
    }
    Map<Integer, String> constants = new TreeMap<>();
    Arrays.stream(httpStatus.getFields())
        .filter(field -> Modifier.isStatic(field.getModifiers()) && field.getType() == int.class)
        .sorted(Comparator.comparing(Field::getName))
        .forEach(field -> constants.putIfAbsent(valueOf(field), field.getName()));
    return constants;
  }

  private static int valueOf(Field field) {
    try {
      return field.getInt(null);
    } catch (IllegalAccessException inaccessible) {
      throw new IllegalStateException(inaccessible);
    }
  }

  /**
   * One status literal passed to a status method.
   */
  private record Finding(String path, int line, String method, int code) {

    static Finding of(JavaParserContext context, MethodCallExpr call, IntegerLiteralExpr literal) {
      String path = call.findCompilationUnit().map(context::relativePath).orElse("<unknown source>");
      return new Finding(path, literal.getBegin().map(position -> position.line).orElse(0), call.getNameAsString(),
          literal.asNumber().intValue());
    }

    String describe(Map<Integer, String> constants) {
      String constant = Optional.ofNullable(constants.get(code))
          .map(name -> "HttpStatus." + name)
          .orElse("an HttpStatus constant");
      return "%s line %d: %s(...) passes %d; use %s".formatted(path, line, method, code, constant);
    }
  }

  private static String configuredMarker() {
    String property = System.getProperty(MARKER_PROPERTY);
    String configured = Objects.nonNull(property) && !property.isBlank() ? property : System.getenv(MARKER_VARIABLE);
    return Objects.isNull(configured) || configured.isBlank() ? DEFAULT_MARKER : configured.trim();
  }
}
