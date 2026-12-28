package dev.quokkify.listener.extension;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import io.qameta.allure.TmsLink;
import org.assertj.core.api.Assertions;
import org.testng.IAnnotationTransformer;
import org.testng.IMethodInterceptor;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;

public class CustomCasesInterceptorDependenciesTest {

  @Test(description = "Regression guard: a selected test keeps its direct and transitive dependencies")
  public void keepsTransitiveDependencies() {
    Assertions.assertThat(runCases("3")).containsExactly("createUser", "activateUser", "checkUser");
  }

  @Test(description = "A selected test without dependencies runs alone")
  public void independentTestRunsAlone() {
    Assertions.assertThat(runCases("4")).containsExactly("independent");
  }

  @Test(description = "A test that ignores missing dependencies runs without them")
  public void ignoredMissingDependenciesAreNotKept() {
    Assertions.assertThat(runCases("5")).containsExactly("runsWithoutDependencies");
  }

  @Test(description = "Regression guard: a test keeps every method that its dependsOnMethods value names")
  public void keepsAllMethodsNamedByOneDependency() {
    Assertions.assertThat(runCases(SeveralMatchesFixtureTest.class, "1"))
        .containsExactlyInAnyOrder("initUser", "initOrder", "check");
    Assertions.assertThat(runCases(SeveralMatchesFixtureTest.class, "2"))
        .containsExactlyInAnyOrder("create", "create", "checkOverloads");
  }

  @Test(description = "Regression guard: a test runs with the selected part of the group it depends on")
  public void partlySelectedGroupIsNotExtended() {
    Assertions.assertThat(runCases(CleanupFixtureTest.class, "2", "3")).containsExactly("createSecond", "cleanup");
  }

  @Test(description = "Regression guard: an alwaysRun test keeps its dependencies when none of them is selected")
  public void alwaysRunTestKeepsItsDependencies() {
    Assertions.assertThat(runCases(CleanupFixtureTest.class, "3"))
        .containsExactlyInAnyOrder("createFirst", "createSecond", "cleanup");
  }

  @Test(description = "Tests whose groups depend on each other do not hang the filter")
  public void dependencyCycleTerminates() {
    List<String> kept = new CopyOnWriteArrayList<>();
    TestNG testng = testng(CyclicFixtureTest.class);
    testng.addListener((IMethodInterceptor) (methods, context) -> {
      CustomCasesInterceptor.filter(methods, List.of("6"))
          .forEach(instance -> kept.add(instance.getMethod().getMethodName()));
      return List.of();
    });

    testng.run();

    Assertions.assertThat(kept).containsExactlyInAnyOrder("first", "second");
  }

  private static List<String> runCases(String... caseIds) {
    return runCases(FixtureTest.class, caseIds);
  }

  private static List<String> runCases(Class<?> fixture, String... caseIds) {
    List<String> executed = new CopyOnWriteArrayList<>();
    TestNG testng = testng(fixture);
    testng.addListener((IMethodInterceptor) (methods, context) ->
        CustomCasesInterceptor.filter(methods, List.of(caseIds)));
    testng.addListener(new ITestListener() {
      @Override
      public void onTestStart(ITestResult result) {
        executed.add(result.getMethod().getMethodName());
      }
    });
    testng.run();
    Assertions.assertThat(testng.getStatus()).as("Fixture suite status, executed: %s", executed).isZero();
    return executed;
  }

  private static TestNG testng(Class<?> fixture) {
    TestNG testng = new TestNG(false);
    testng.setUseDefaultListeners(false);
    testng.setServiceLoaderClassLoader(new URLClassLoader(new URL[0], null));
    testng.setTestClasses(new Class<?>[] {fixture});
    testng.addListener(new IAnnotationTransformer() {
      @Override
      public void transform(ITestAnnotation annotation, Class testClass, Constructor testConstructor, Method testMethod) {
        if (Objects.nonNull(testMethod) && fixture.equals(testMethod.getDeclaringClass())) {
          annotation.setEnabled(true);
        }
      }
    });
    return testng;
  }

  // The fixtures are disabled so the outer run skips them; testng enables them for the nested TestNG run only.
  public static class FixtureTest {

    @TmsLink("1")
    @Test(enabled = false, groups = "user")
    public void createUser() {
    }

    @TmsLink("2")
    @Test(enabled = false, dependsOnGroups = "user")
    public void activateUser() {
    }

    @TmsLink("3")
    @Test(enabled = false, dependsOnMethods = "activateUser")
    public void checkUser() {
    }

    @TmsLink("4")
    @Test(enabled = false)
    public void independent() {
    }

    @TmsLink("5")
    @Test(enabled = false, dependsOnMethods = "createUser", ignoreMissingDependencies = true)
    public void runsWithoutDependencies() {
    }
  }

  public static class SeveralMatchesFixtureTest {

    @DataProvider
    public Object[][] rows() {
      return new Object[][] {{"row"}};
    }

    @Test(enabled = false)
    public void initUser() {
    }

    @Test(enabled = false)
    public void initOrder() {
    }

    @TmsLink("1")
    @Test(enabled = false, dependsOnMethods = "init.*")
    public void check() {
    }

    @Test(enabled = false)
    public void create() {
    }

    @Test(enabled = false, dataProvider = "rows")
    public void create(String row) {
      Assertions.assertThat(row).isEqualTo("row");
    }

    @TmsLink("2")
    @Test(enabled = false, dependsOnMethods = "create")
    public void checkOverloads() {
    }
  }

  public static class CleanupFixtureTest {

    @TmsLink("1")
    @Test(enabled = false, groups = "data")
    public void createFirst() {
    }

    @TmsLink("2")
    @Test(enabled = false, groups = "data")
    public void createSecond() {
    }

    @TmsLink("3")
    @Test(enabled = false, dependsOnGroups = "data", alwaysRun = true)
    public void cleanup() {
    }
  }

  public static class CyclicFixtureTest {

    @TmsLink("6")
    @Test(enabled = false, groups = "a", dependsOnGroups = "b")
    public void first() {
    }

    @TmsLink("7")
    @Test(enabled = false, groups = "b", dependsOnGroups = "a")
    public void second() {
    }
  }
}
