package dev.quokkify.test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.quokkify.annotation.Sequential;
import dev.quokkify.annotation.TestGroup;
import dev.quokkify.config.ConfigRegistry;
import dev.quokkify.config.TestNGExtension;
import dev.quokkify.listener.extension.SingleGroupListener;
import dev.quokkify.listener.lifecycle.SuiteListener;

import org.assertj.core.api.Assertions;
import org.testng.IAlterSuiteListener;
import org.testng.IAnnotationTransformer;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * Since TestNG 7.13 a method runs once per {@code <include>} that names it.
 */
public class OverloadedTestMethodsTest {

  private static final String GROUP_OPTION = "TEST_GROUP";
  private static final String GROUP = "overloads";

  @Test(description = "Regression guard: SuiteListener runs each overload of a test method once")
  public void suiteListenerRunsEachOverloadOnce() {
    Assertions.assertThat(run(new SuiteListener())).containsExactlyInAnyOrder("overloaded[]", "overloaded[row]");
  }

  @Sequential
  @Test(description = "Regression guard: SingleGroupListener runs each overload of a test method once")
  public void singleGroupListenerRunsEachOverloadOnce() {
    TestNGExtension config = ConfigRegistry.getMutable(TestNGExtension.class);
    String previous = config.setProperty(GROUP_OPTION, GROUP);
    try {
      Assertions.assertThat(run(new SingleGroupListener()))
          .containsExactlyInAnyOrder("overloaded[]", "overloaded[row]");
    } finally {
      if (Objects.isNull(previous)) {
        config.removeProperty(GROUP_OPTION);
      } else {
        config.setProperty(GROUP_OPTION, previous);
      }
    }
  }

  private static List<String> run(IAlterSuiteListener suiteListener) {
    List<String> executed = new CopyOnWriteArrayList<>();
    TestNG testng = new TestNG(false);
    testng.setUseDefaultListeners(false);
    testng.setServiceLoaderClassLoader(new URLClassLoader(new URL[0], null));
    testng.addListener(new IAlterSuiteListener() {
      @Override
      public void alter(List<XmlSuite> suites) {
        suiteListener.alter(suites);
      }
    });
    testng.addListener(new ITestListener() {
      @Override
      public void onTestStart(ITestResult result) {
        executed.add(result.getMethod().getMethodName() + List.of(result.getParameters()));
      }
    });
    testng.addListener(new IAnnotationTransformer() {
      @Override
      public void transform(ITestAnnotation annotation, Class testClass, Constructor testConstructor, Method testMethod) {
        if (Objects.nonNull(testMethod) && FixtureTest.class.equals(testMethod.getDeclaringClass())) {
          annotation.setEnabled(true);
        }
      }
    });
    XmlSuite suite = new XmlSuite();
    suite.setName("Overloads fixture");
    XmlTest test = new XmlTest(suite);
    test.setName("Fixture");
    test.setXmlClasses(List.of(new XmlClass(FixtureTest.class)));
    testng.setXmlSuites(new ArrayList<>(List.of(suite)));
    testng.run();
    Assertions.assertThat(testng.getStatus()).as("Fixture suite status, executed: %s", executed).isZero();
    return executed;
  }

  // Disabled so the outer run skips it; run enables it for the nested TestNG run only.
  public static class FixtureTest {

    @DataProvider
    public Object[][] rows() {
      return new Object[][] {{"row"}};
    }

    @TestGroup(GROUP)
    @Test(enabled = false)
    public void overloaded() {
    }

    @TestGroup(GROUP)
    @Test(enabled = false, dataProvider = "rows")
    public void overloaded(String row) {
      Assertions.assertThat(row).isEqualTo("row");
    }
  }
}
