package dev.quokkify.listener.extension;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import dev.quokkify.util.SplitUtils;
import dev.quokkify.util.TestUtils;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.testng.IMethodInstance;
import org.testng.IMethodInterceptor;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;

/**
 * Interceptor filters tests to run. Skip tests that are not in the env variable {@value #TEST_CASE_IDS_TO_RUN_ENV_NAME}
 * and that the selected tests do not depend on.
 */
public class CustomCasesInterceptor implements IMethodInterceptor {

  private static final Logger LOG = LogManager.getLogger();
  private static final String TEST_CASE_IDS_TO_RUN_ENV_NAME = "TEST_CASE_IDS";
  private static final List<String> TEST_CASE_IDS = SplitUtils.splitEnvVariable(TEST_CASE_IDS_TO_RUN_ENV_NAME);

  @Override
  public List<IMethodInstance> intercept(List<IMethodInstance> methods, ITestContext context) {
    return TEST_CASE_IDS.isEmpty() ? methods : filter(methods, TEST_CASE_IDS);
  }

  static List<IMethodInstance> filter(List<IMethodInstance> methods, List<String> requiredIds) {
    List<ITestNGMethod> available = methods.stream().map(IMethodInstance::getMethod).toList();
    List<ITestNGMethod> required = available.stream()
        .filter(method -> isTestRequired(TestUtils.getTmsLinks(method), requiredIds))
        .toList();
    Set<ITestNGMethod> kept = TestUtils.withDependencies(required, available);
    LOG.info("After filtering, the following list of cases was formed: {}; tests kept as their dependencies: {}",
        required.stream().flatMap(method -> TestUtils.getTmsLinks(method).stream()).collect(Collectors.joining(", ")),
        kept.size() - required.size());
    return methods.stream()
        .filter(methodInstance -> kept.contains(methodInstance.getMethod()))
        .collect(Collectors.toList());
  }

  static boolean isTestRequired(List<String> caseIds, List<String> requiredIds) {
    return caseIds.stream().anyMatch(requiredIds::contains);
  }
}
