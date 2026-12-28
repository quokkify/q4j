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
import org.testng.DependencyMap;
import org.testng.ITestNGMethod;
import org.testng.TestNGException;
import org.testng.internal.MethodHelper;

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
   * Adds to the selected test methods the ones they cannot run without, directly or transitively.
   *
   * <p>Meant for an {@link org.testng.IMethodInterceptor} that removes methods. TestNG aborts the run when a method
   * stays in the list, but all methods that one of its {@code dependsOnMethods} or {@code dependsOnGroups} values
   * names are gone. Such a method gets all its dependencies back. A method that TestNG can run with the selected
   * part of its dependencies, or that has {@code ignoreMissingDependencies}, is left as it is.
   *
   * @param selected  the test methods to run
   * @param available all test methods the interceptor received
   * @return the selected methods and the added dependencies
   */
  public static Set<ITestNGMethod> withDependencies(Collection<ITestNGMethod> selected,
                                                    Collection<ITestNGMethod> available) {
    DependencyMap selectedMethods = dependencyMap(selected);
    DependencyMap availableMethods = dependencyMap(available);
    Set<ITestNGMethod> kept = new LinkedHashSet<>(selected);
    Deque<ITestNGMethod> pending = new ArrayDeque<>(kept);
    while (!pending.isEmpty()) {
      ITestNGMethod method = pending.pop();
      if (hasDependencies(method, selectedMethods) || !hasDependencies(method, availableMethods)) {
        continue;
      }
      for (ITestNGMethod dependency : findDependencies(method, available, availableMethods)) {
        if (kept.add(dependency)) {
          pending.push(dependency);
        }
      }
    }
    return kept;
  }

  /**
   * Removes from the selected test methods the ones that cannot run without the methods that are not selected.
   *
   * <p>The opposite of {@link #withDependencies(Collection, Collection)}, with the same rule for a missing dependency.
   * A method whose dependency is not among the available methods either stays, so that TestNG reports the mistake.
   *
   * @param selected  the test methods to run
   * @param available all test methods the interceptor received
   * @return the selected methods that can run, directly and transitively, without the other available methods
   */
  public static Set<ITestNGMethod> withoutDependents(Collection<ITestNGMethod> selected,
                                                     Collection<ITestNGMethod> available) {
    DependencyMap availableMethods = dependencyMap(available);
    Set<ITestNGMethod> kept = new LinkedHashSet<>(selected);
    boolean removed;
    do {
      DependencyMap keptMethods = dependencyMap(kept);
      removed = kept.removeIf(
          method -> !hasDependencies(method, keptMethods) && hasDependencies(method, availableMethods));
    } while (removed);
    return kept;
  }

  private static DependencyMap dependencyMap(Collection<ITestNGMethod> methods) {
    return new DependencyMap(methods.toArray(new ITestNGMethod[0]));
  }

  /**
   * Asks TestNG itself: it builds the run with the same map and aborts on the same exception.
   */
  private static boolean hasDependencies(ITestNGMethod method, DependencyMap methods) {
    try {
      for (String name : method.getMethodsDependedUpon()) {
        methods.getMethodDependingOn(name, method);
      }
      for (String group : method.getGroupsDependedUpon()) {
        methods.getMethodsThatBelongTo(group, method);
      }
      return true;
    } catch (TestNGException e) {
      return false;
    }
  }

  private static Set<ITestNGMethod> findDependencies(ITestNGMethod method, Collection<ITestNGMethod> available,
                                                     DependencyMap availableMethods) {
    // DependencyMap gives one method per dependsOnMethods value, a pattern or an overloaded name can match several
    Set<ITestNGMethod> dependencies = new LinkedHashSet<>(Arrays.asList(
        MethodHelper.findDependedUponMethods(method, available.toArray(new ITestNGMethod[0]))));
    for (String group : method.getGroupsDependedUpon()) {
      dependencies.addAll(availableMethods.getMethodsThatBelongTo(group, method));
    }
    return dependencies;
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
