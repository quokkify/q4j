package dev.quokkify.testrail.listeners;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.quokkify.annotation.Sequential;
import dev.quokkify.testrail.configs.TestRailConfiguration;
import dev.quokkify.testrail.models.TestData;
import dev.quokkify.testrail.utils.TestRailHelper;

import io.qameta.allure.Allure;
import io.qameta.allure.AllureLifecycle;
import io.qameta.allure.AllureResultsWriter;
import io.qameta.allure.Issue;
import io.qameta.allure.TmsLink;
import io.qameta.allure.model.Link;
import io.qameta.allure.model.Status;
import io.qameta.allure.model.TestResult;
import io.qameta.allure.model.TestResultContainer;
import io.qameta.allure.testng.AllureTestNg;
import org.mockito.MockedStatic;
import org.testng.IAnnotationTransformer;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Runs TestNG programmatically to prove that the Allure listeners only decorate the report: TestNG replaces the
 * outcome of a test with any exception thrown by a listener.
 */
public class AllureListenersTestNgRunTest {

  private static final String TMS_PATTERN_PROPERTY = "allure.link.tms.pattern";
  private static final String FAILURE_REASON = "real failure reason";
  private static final int RUN_ID = 7;
  private static final int CASE_ID = 12;
  private static final int TEST_ID = 99;

  @TmsLink("TR_ALLURE_LISTENERS_1")
  @Sequential
  @Test(description = "Regression guard: a missing allure.link.tms.pattern does not fail the test with an NPE")
  public void missingTmsPatternDoesNotFailTest() {
    TestResult result = runInTestRailRun(LinkedSampleTest.class);

    assertThat(result.getStatus()).isEqualTo(Status.PASSED);
    assertThat(result.getLinks()).extracting(Link::getName, Link::getUrl)
        .containsExactly(tuple("C12", null), tuple("T99", null));
  }

  @TmsLink("TR_ALLURE_LISTENERS_2")
  @Sequential
  @Test(description = "The case link is renamed and a link to the test of the TestRail run is added")
  public void linksToTestOfTestRailRun() {
    System.setProperty(TMS_PATTERN_PROPERTY, "https://testrail.example.com/index.php?/cases/view/{}");
    try {
      TestResult result = runInTestRailRun(LinkedSampleTest.class);

      assertThat(result.getStatus()).isEqualTo(Status.PASSED);
      assertThat(result.getLinks()).extracting(Link::getName, Link::getUrl).containsExactly(
          tuple("C12", "https://testrail.example.com/index.php?/cases/view/12"),
          tuple("T99", "https://testrail.example.com/index.php?/tests/view/99"));
    } finally {
      System.clearProperty(TMS_PATTERN_PROPERTY);
    }
  }

  @TmsLink("TR_ALLURE_LISTENERS_3")
  @Sequential
  @Test(description = "Regression guard: a test without @TmsLink runs while TestRail is enabled")
  public void testWithoutTmsLinkRuns() {
    TestResult result = runInTestRailRun(NotLinkedSampleTest.class);

    assertThat(result.getStatus()).isEqualTo(Status.PASSED);
    assertThat(result.getLinks()).isEmpty();
  }

  @TmsLink("TR_ALLURE_LISTENERS_4")
  @Sequential
  @Test(description = "Regression guard: a test with only an @Issue link runs while TestRail is disabled")
  public void testWithOnlyIssueLinkRuns() {
    TestResult result = run(new AllureLinkToTestRailRunListener(config(null)), IssueSampleTest.class);

    assertThat(result.getStatus()).isEqualTo(Status.PASSED);
    assertThat(result.getLinks()).extracting(Link::getName).containsExactly("BUG-1");
  }

  @TmsLink("TR_ALLURE_LISTENERS_5")
  @Sequential
  @Test(description = "Regression guard: a test linked to two cases runs and both case links are renamed")
  public void testLinkedToTwoCasesRuns() {
    TestResult result = run(new AllureLinkToTestRailRunListener(config(null)), TwoCasesSampleTest.class);

    assertThat(result.getStatus()).isEqualTo(Status.PASSED);
    assertThat(result.getLinks()).extracting(Link::getName).containsExactlyInAnyOrder("C12", "C13");
  }

  @TmsLink("TR_ALLURE_LISTENERS_6")
  @Sequential
  @Test(description = "Regression guard: a case outside the TestRail run does not hide the failure reason")
  public void caseOutsideRunKeepsFailureReason() {
    try (MockedStatic<TestRailHelper> helper = mockStatic(TestRailHelper.class)) {
      helper.when(() -> TestRailHelper.getTestRunId(CASE_ID))
          .thenThrow(new RuntimeException("Test case was not found in any test run"));

      assertFailedWithItsOwnReason(
          run(new AllureLinkToTestRailRunListener(config(RUN_ID)), FailingLinkedSampleTest.class));
    }
  }

  @TmsLink("TR_ALLURE_LISTENERS_7")
  @Sequential
  @Test(description = "Regression guard: unavailable TestRail data does not hide the failure reason")
  public void unavailableTestRailKeepsFailureReason() {
    try (MockedStatic<TestRailHelper> helper = mockStatic(TestRailHelper.class)) {
      // TestRailDataGenerator loads the run in its static initializer, so an unavailable TestRail is a LinkageError
      helper.when(() -> TestRailHelper.getTestRunId(CASE_ID))
          .thenThrow(new ExceptionInInitializerError("TestRail is unavailable"));

      assertFailedWithItsOwnReason(
          run(new AllureLinkToTestRailRunListener(config(RUN_ID)), FailingLinkedSampleTest.class));
    }
  }

  @TmsLink("TR_ALLURE_LISTENERS_8")
  @Sequential
  @Test(description = "Regression guard: a case id that is not an int does not hide the failure reason")
  public void notIntCaseIdKeepsFailureReason() {
    try (MockedStatic<TestRailHelper> helper = mockStatic(TestRailHelper.class)) {
      assertFailedWithItsOwnReason(run(enabledStructureListener(), FailingNotIntCaseSampleTest.class));
    }
  }

  @TmsLink("TR_ALLURE_LISTENERS_9")
  @Sequential
  @Test(description = "Regression guard: a TestRail client that can not be created does not abort the run")
  public void notConfiguredTestRailDoesNotAbortRun() {
    try (MockedStatic<TestRailHelper> helper = mockStatic(TestRailHelper.class)) {
      // TestRailHelper creates the client in its static initializer, which fails without TESTRAIL_URL
      helper.when(TestRailHelper::getBreadCrumbs).thenThrow(new ExceptionInInitializerError("TESTRAIL_URL is not set"));

      assertThat(run(enabledStructureListener(), LinkedSampleTest.class).getStatus()).isEqualTo(Status.PASSED);
    }
  }

  @TmsLink("TR_ALLURE_LISTENERS_10")
  @Sequential
  @Test(description = "A case link is renamed when the @TmsLink value has surrounding spaces")
  public void paddedCaseLinkIsRenamed() {
    TestResult result = run(new AllureLinkToTestRailRunListener(config(null)), PaddedCaseSampleTest.class);

    assertThat(result.getLinks()).extracting(Link::getName).containsExactly("C12");
  }

  private static TestRailCaseStructureToAllureListener enabledStructureListener() {
    TestRailCaseStructureToAllureListener listener = new TestRailCaseStructureToAllureListener();
    assertThat(listener.isEnabled()).as("Listener enabled by ENABLE_TMS_STRUCTURE_IN_ALLURE").isTrue();
    return listener;
  }

  private static void assertFailedWithItsOwnReason(TestResult result) {
    assertThat(result.getStatus()).isEqualTo(Status.FAILED);
    assertThat(result.getStatusDetails().getMessage()).isEqualTo(FAILURE_REASON);
  }

  private static TestResult runInTestRailRun(Class<?> testClass) {
    TestData test = new TestData().setId(TEST_ID).setCaseId(CASE_ID);
    try (MockedStatic<TestRailHelper> helper = mockStatic(TestRailHelper.class)) {
      helper.when(() -> TestRailHelper.getTestRunId(CASE_ID)).thenReturn(RUN_ID);
      helper.when(() -> TestRailHelper.getActualTest(RUN_ID, CASE_ID)).thenReturn(test);
      return run(new AllureLinkToTestRailRunListener(config(RUN_ID)), testClass);
    }
  }

  private static TestRailConfiguration config(Integer testRailId) {
    TestRailConfiguration config = mock(TestRailConfiguration.class);
    when(config.isTestrailDisabled()).thenReturn(false);
    when(config.testRailId()).thenReturn(Objects.toString(testRailId, null));
    return config;
  }

  private static TestResult run(ITestNGListener listener, Class<?> testClass) {
    RecordingResultsWriter writer = new RecordingResultsWriter();
    AllureLifecycle previous = Allure.getLifecycle();
    AllureLifecycle lifecycle = new AllureLifecycle(writer);
    Allure.setLifecycle(lifecycle);
    try {
      TestNG testNg = testNg(testClass);
      testNg.addListener(new AllureTestNg(lifecycle));
      testNg.addListener(listener);
      testNg.run();
    } finally {
      Allure.setLifecycle(previous);
    }
    assertThat(writer.results).as("Allure results of %s", testClass.getSimpleName()).hasSize(1);
    return writer.results.get(0);
  }

  private static TestNG testNg(Class<?> testClass) {
    TestNG testNg = new TestNG(false);
    testNg.setVerbose(0);
    // keep the nested run free of the classpath ServiceLoader listeners (SuiteListener would regenerate its suite)
    testNg.setServiceLoaderClassLoader(new URLClassLoader(new URL[0], null));
    testNg.setTestClasses(new Class<?>[] {testClass});
    testNg.addListener(new IAnnotationTransformer() {
      @Override
      public void transform(ITestAnnotation annotation, Class ignored, Constructor testConstructor, Method testMethod) {
        if (Objects.nonNull(testMethod) && testClass.equals(testMethod.getDeclaringClass())) {
          annotation.setEnabled(true);
        }
      }
    });
    return testNg;
  }

  // The sample classes below are disabled so the outer run skips them; testNg enables them for the nested run only.
  private static final class LinkedSampleTest {

    @TmsLink("12")
    @Test(enabled = false)
    public void sample() {
      assertThat(CASE_ID).isPositive();
    }
  }

  private static final class PaddedCaseSampleTest {

    @TmsLink(" 12 ")
    @Test(enabled = false)
    public void sample() {
      assertThat(CASE_ID).isPositive();
    }
  }

  private static final class NotLinkedSampleTest {

    @Test(enabled = false)
    public void sample() {
      assertThat(CASE_ID).isPositive();
    }
  }

  private static final class IssueSampleTest {

    @Issue("BUG-1")
    @Test(enabled = false)
    public void sample() {
      assertThat(CASE_ID).isPositive();
    }
  }

  private static final class TwoCasesSampleTest {

    @TmsLink("12")
    @TmsLink("13")
    @Test(enabled = false)
    public void sample() {
      assertThat(CASE_ID).isPositive();
    }
  }

  private static final class FailingLinkedSampleTest {

    @TmsLink("12")
    @Test(enabled = false)
    public void sample() {
      fail(FAILURE_REASON);
    }
  }

  private static final class FailingNotIntCaseSampleTest {

    @TmsLink("12345678901")
    @Test(enabled = false)
    public void sample() {
      fail(FAILURE_REASON);
    }
  }

  private static final class RecordingResultsWriter implements AllureResultsWriter {

    private final List<TestResult> results = new CopyOnWriteArrayList<>();

    @Override
    public void write(TestResult testResult) {
      results.add(testResult);
    }

    @Override
    public void write(TestResultContainer testResultContainer) {
      // containers are not needed
    }

    @Override
    public void write(String source, InputStream attachment) {
      // attachments are not needed
    }
  }
}
