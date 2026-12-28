package dev.quokkify.jira.listeners;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.quokkify.constant.BugExecutionScope;

import io.qameta.allure.TmsLink;
import org.assertj.core.api.Assertions;
import org.testng.IAnnotationTransformer;
import org.testng.IMethodInterceptor;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;

public class BugTrackerListenerTest {

  @Test(description = "Regression guard: tests that depend on a test with a bug are excluded together with it")
  public void dependentsOfTestsWithBugsAreExcluded() {
    Assertions.assertThat(run(BugExecutionScope.EXCLUDE_TESTS_WITH_BUGS, "2"))
        .containsExactlyInAnyOrder("createUser", "independent", "runsWithoutDependencies");
  }

  @Test(description = "Regression guard: a test with a bug keeps the tests it depends on")
  public void dependenciesOfTestsWithBugsAreKept() {
    Assertions.assertThat(run(BugExecutionScope.TESTS_WITH_BUGS, "2"))
        .contains("createUser", "activateUser")
        .doesNotContain("independent", "runsWithoutDependencies");
  }

  @Test(description = "All tests run when the scope is ALL_TESTS")
  public void allTestsRunInAllTestsScope() {
    Assertions.assertThat(run(BugExecutionScope.ALL_TESTS, "2")).containsExactlyInAnyOrder(
        "createUser", "activateUser", "checkUser", "independent", "runsWithoutDependencies");
  }

  @Test(description = "Regression guard: a bug in one test of a group keeps the tests that depend on the group")
  public void dependentsOfGroupStayWhileOneOfItsTestsRuns() {
    Assertions.assertThat(run(GroupFixtureTest.class, BugExecutionScope.EXCLUDE_TESTS_WITH_BUGS, "1"))
        .containsExactlyInAnyOrder("secondSmoke", "regression", "afterRegression");
  }

  @Test(description = "Regression guard: tests that depend on a group are excluded when all its tests have bugs")
  public void dependentsOfGroupAreExcludedWithTheWholeGroup() {
    Assertions.assertThat(run(GroupFixtureTest.class, BugExecutionScope.EXCLUDE_TESTS_WITH_BUGS, "1", "2")).isEmpty();
  }

  private static List<String> run(BugExecutionScope scope, String... casesWithBugs) {
    return run(FixtureTest.class, scope, casesWithBugs);
  }

  private static List<String> run(Class<?> fixture, BugExecutionScope scope, String... casesWithBugs) {
    List<String> executed = new CopyOnWriteArrayList<>();
    TestNG testng = new TestNG(false);
    testng.setUseDefaultListeners(false);
    testng.setServiceLoaderClassLoader(new URLClassLoader(new URL[0], null));
    testng.setTestClasses(new Class<?>[] {fixture});
    testng.addListener((IMethodInterceptor) (methods, context) ->
        BugTrackerListener.filterByBugs(methods, scope, List.of(casesWithBugs)));
    testng.addListener(new ITestListener() {
      @Override
      public void onTestStart(ITestResult result) {
        executed.add(result.getMethod().getMethodName());
      }
    });
    testng.addListener(new IAnnotationTransformer() {
      @Override
      public void transform(ITestAnnotation annotation, Class testClass, Constructor testConstructor, Method testMethod) {
        if (Objects.nonNull(testMethod) && fixture.equals(testMethod.getDeclaringClass())) {
          annotation.setEnabled(true);
        }
      }
    });
    testng.run();
    Assertions.assertThat(testng.hasFailure() || testng.hasSkip())
        .as("Failed or skipped fixture tests, executed: %s", executed).isFalse();
    return executed;
  }

  // The fixtures are disabled so the outer run skips them; run enables them for the nested TestNG run only.
  public static class FixtureTest {

    @TmsLink("1")
    @Test(enabled = false)
    public void createUser() {
    }

    @TmsLink("2")
    @Test(enabled = false, dependsOnMethods = "createUser")
    public void activateUser() {
    }

    @Test(enabled = false, dependsOnMethods = "activateUser")
    public void checkUser() {
    }

    @TmsLink("4")
    @Test(enabled = false)
    public void independent() {
    }

    @TmsLink("5")
    @Test(enabled = false, dependsOnMethods = "activateUser", ignoreMissingDependencies = true)
    public void runsWithoutDependencies() {
    }
  }

  public static class GroupFixtureTest {

    @TmsLink("1")
    @Test(enabled = false, groups = "smoke")
    public void firstSmoke() {
    }

    @TmsLink("2")
    @Test(enabled = false, groups = "smoke")
    public void secondSmoke() {
    }

    @TmsLink("3")
    @Test(enabled = false, dependsOnGroups = "smoke")
    public void regression() {
    }

    @Test(enabled = false, dependsOnMethods = "regression")
    public void afterRegression() {
    }
  }
}
