package dev.quokkify.testrail.listeners;

import dev.quokkify.config.ConfigRegistry;
import dev.quokkify.testrail.configs.TestRailConfiguration;
import dev.quokkify.testrail.utils.TestRailHelper;
import dev.quokkify.util.TestUtils;

import io.qameta.allure.Allure;
import io.qameta.allure.util.ResultsUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.testng.ITestListener;
import org.testng.ITestResult;

/**
 * Listener responsible for updating links in the Allure Report.
 * This listener adds dynamic links to test cases in Test Runs.
 *
 * <p>
 * The links relate to test management systems, such as TestRail or Jira, and
 * are dynamically generated for each Test Run.
 * </p>
 *
 * <ul>
 *   <li><b>Original Case:</b> C12345</li>
 *   <li><b>Dynamic Case:</b> Txxxxx (from a dynamic Test Run)</li>
 * </ul>
 *
 * <b>@TmsLink("12345")</b>
 * This annotation links the listener to the corresponding test case in the test management system.
 *
 * <p>
 * Tests without {@code @TmsLink} are left unchanged. Errors are logged and never fail the tests.
 * </p>
 */
public class AllureLinkToTestRailRunListener implements ITestListener {

  private static final Logger LOG = LogManager.getLogger(AllureLinkToTestRailRunListener.class);

  private final TestRailConfiguration config;

  public AllureLinkToTestRailRunListener() {
    this(ConfigRegistry.get(TestRailConfiguration.class));
  }

  AllureLinkToTestRailRunListener(TestRailConfiguration config) {
    this.config = config;
  }

  @Override
  public void onTestStart(ITestResult testResult) {
    TestUtils.getTmsLinks(testResult.getMethod()).forEach(this::updateLinks);
  }

  private void updateLinks(String caseId) {
    try {
      renameCaseLink(caseId);
      if (!config.isTestrailDisabled() && NumberUtils.isCreatable(config.testRailId())) {
        addTestLink(caseId);
      }
    } catch (RuntimeException | LinkageError e) {
      // LinkageError: TestRailDataGenerator loads the run in its static initializer
      LOG.warn("Can not update Allure links of test case '{}'", caseId, e);
    }
  }

  private static void renameCaseLink(String caseId) {
    Allure.getLifecycle().updateTest(allureTestResult ->
        allureTestResult.getLinks()
            .stream()
            .filter(link -> caseId.equals(StringUtils.trim(link.getName())))
            .findFirst()
            .ifPresent(link -> link.setName("C%s".formatted(caseId))));
  }

  private static void addTestLink(String caseId) {
    int originalTestCaseId = Integer.parseInt(caseId);
    int currentTestRunId = TestRailHelper.getTestRunId(originalTestCaseId);
    String testId = String.valueOf(TestRailHelper.getActualTest(currentTestRunId, originalTestCaseId).getId());
    // the url is null when allure.link.tms.pattern is not set
    String url = ResultsUtils.createTmsLink(testId).getUrl();
    Allure.link("T%s".formatted(testId), Strings.CS.replace(url, "cases", "tests"));
  }
}
