package dev.quokkify.util;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import io.qameta.allure.TmsLink;
import org.testng.ITestNGMethod;

/**
 * Utility class for working with TestNG test annotations.
 */
public class TestUtils {

  private TestUtils() {
  }

  /**
   * Retrieves a specific annotation from a TestNG test method.
   *
   * @param test           the TestNG test method
   * @param annotationType the type of the annotation to retrieve
   * @param <T>            the type of the annotation
   * @return the annotation if found, or {@code null} if the annotation is not present on the method
   */
  public static <T extends Annotation> T getTestAnnotation(ITestNGMethod test, Class<T> annotationType) {
    Method method = test.getConstructorOrMethod().getMethod();
    return Objects.isNull(method) ? null : method.getAnnotation(annotationType);
  }

  /**
   * Reads repeatable {@link TmsLink} annotations of a method; falls back to the declaring class when the method has none.
   *
   * @param method the test method
   * @return non-blank trimmed distinct link values in declaration order, never {@code null}
   */
  public static List<String> getTmsLinks(Method method) {
    List<String> links = values(method.getAnnotationsByType(TmsLink.class));
    return links.isEmpty() ? values(method.getDeclaringClass().getAnnotationsByType(TmsLink.class)) : links;
  }

  /**
   * Reads repeatable {@link TmsLink} annotations of a TestNG method.
   *
   * @param method the TestNG test method
   * @return link values as in {@link #getTmsLinks(Method)}, or an empty list when the method has no reflection method
   */
  public static List<String> getTmsLinks(ITestNGMethod method) {
    Method reflectionMethod = method.getConstructorOrMethod().getMethod();
    return Objects.isNull(reflectionMethod) ? List.of() : getTmsLinks(reflectionMethod);
  }

  /**
   * Collects test methods together with every method they depend on, directly or transitively.
   *
   * <p>Meant for an {@link org.testng.IMethodInterceptor} that removes methods: TestNG aborts the run when a method
   * stays in the list without a method it depends on. The dependencies of a method with
   * {@code ignoreMissingDependencies} are not collected, because TestNG runs it without them.
   *
   * <p>Interceptors see dependencies since TestNG 7.13. With an older version the result holds only the given methods.
   *
   * @param methods the test methods to start from
   * @return the given methods and their dependencies
   */
  public static Set<ITestNGMethod> withDependencies(Collection<ITestNGMethod> methods) {
    Set<ITestNGMethod> collected = new LinkedHashSet<>(methods);
    Deque<ITestNGMethod> pending = new ArrayDeque<>(collected);
    while (!pending.isEmpty()) {
      ITestNGMethod method = pending.pop();
      if (method.ignoreMissingDependencies()) {
        continue;
      }
      for (ITestNGMethod dependency : method.upstreamDependencies()) {
        if (collected.add(dependency)) {
          pending.push(dependency);
        }
      }
    }
    return collected;
  }

  private static List<String> values(TmsLink[] annotations) {
    return Arrays.stream(annotations)
        .map(TmsLink::value)
        .filter(Objects::nonNull)
        .map(String::trim)
        .filter(value -> !value.isEmpty())
        .distinct()
        .toList();
  }
}
