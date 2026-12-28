package dev.quokkify.jira.listeners;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import dev.quokkify.config.ConfigRegistry;
import dev.quokkify.constant.BugExecutionScope;
import dev.quokkify.constant.StringConstant;
import dev.quokkify.jira.configs.JiraConfiguration;
import dev.quokkify.jira.services.JiraService;
import dev.quokkify.util.TestUtils;

import com.atlassian.jira.rest.client.api.domain.Issue;
import io.qameta.allure.TmsLink;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.testng.IExecutionListener;
import org.testng.IMethodInstance;
import org.testng.IMethodInterceptor;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;

/**
 * Listener for skipping tests which are marked as bugs in Jira tickets.
 * When tests with bugs are excluded, the tests that depend on them are excluded too.
 * When only tests with bugs run, the tests they depend on run as well.
 */
public class BugTrackerListener implements IMethodInterceptor, IExecutionListener {

  private static final Logger LOG = LogManager.getLogger(BugTrackerListener.class);
  private static final JiraConfiguration CONFIG = ConfigRegistry.get(JiraConfiguration.class);
  private List<String> disabledTestCases = Collections.emptyList();

  @Override
  public void onExecutionStart() {
    if (!isJiraEnabled()) {
      return;
    }
    if (!bugExecutionScope().equals(BugExecutionScope.ALL_TESTS)) {
      JiraService jiraService = new JiraService(CONFIG.jiraUrl(), CONFIG.jiraToken());
      List<Issue> ticketsWithBug = jiraService.getIssues(CONFIG.jiraBugQuery());
      disabledTestCases =
          jiraService.getBugsWithTestCases(ticketsWithBug, CONFIG.jiraBugMarker()).values().stream()
              .flatMap(Collection::stream).distinct().toList();
      LOG.info("Collected disabled test cases via Jira: '{}'",
          String.join(StringConstant.COMMA_SPACE, disabledTestCases));
    }
  }

  @Override
  public List<IMethodInstance> intercept(List<IMethodInstance> methods, ITestContext context) {
    List<IMethodInstance> methodInstancesList = isJiraEnabled()
        ? filterByBugs(methods, bugExecutionScope(), disabledTestCases)
        : methods;
    String resultMethods = methodInstancesList.stream()
        .filter(methodInstances ->
            Objects.nonNull(TestUtils.getTestAnnotation(methodInstances.getMethod(), TmsLink.class)))
        .map(methodInstances ->
            TestUtils.getTestAnnotation(methodInstances.getMethod(), TmsLink.class).value())
        .collect(Collectors.joining(StringConstant.COMMA_SPACE)).trim();
    if (!resultMethods.isEmpty()) {
      LOG.debug("Test cases for execute: {}", resultMethods);
    }
    return methodInstancesList;
  }

  static List<IMethodInstance> filterByBugs(List<IMethodInstance> methods, BugExecutionScope scope,
                                            List<String> casesWithBugs) {
    List<ITestNGMethod> selected = methods.stream()
        .filter(getBugExecutionScopePredicate(scope, casesWithBugs))
        .map(IMethodInstance::getMethod)
        .toList();
    Set<ITestNGMethod> kept = scope.equals(BugExecutionScope.EXCLUDE_TESTS_WITH_BUGS)
        ? withoutDependentsOfExcluded(methods, selected)
        : TestUtils.withDependencies(selected);
    return methods.stream().filter(methodInstance -> kept.contains(methodInstance.getMethod())).toList();
  }

  private static Set<ITestNGMethod> withoutDependentsOfExcluded(List<IMethodInstance> methods,
                                                                List<ITestNGMethod> selected) {
    Set<ITestNGMethod> excluded = methods.stream().map(IMethodInstance::getMethod).collect(Collectors.toSet());
    selected.forEach(excluded::remove);
    List<ITestNGMethod> dependents = selected.stream()
        .filter(method -> !Collections.disjoint(TestUtils.withDependencies(List.of(method)), excluded))
        .toList();
    if (!dependents.isEmpty()) {
      LOG.info("Excluded tests that depend on tests with bugs: '{}'", dependents.stream()
          .map(ITestNGMethod::getQualifiedName).sorted().collect(Collectors.joining(StringConstant.COMMA_SPACE)));
    }
    Set<ITestNGMethod> kept = new HashSet<>(selected);
    dependents.forEach(kept::remove);
    return kept;
  }

  private static boolean isTestEnabled(TmsLink testCaseIdAnnotation, List<String> casesWithBugs) {
    return Objects.nonNull(testCaseIdAnnotation)
        && Objects.nonNull(testCaseIdAnnotation.value())
        && casesWithBugs.stream()
        .filter(Objects::nonNull)
        .map(String::trim)
        .filter(string -> !string.isBlank())
        .noneMatch(caseId -> caseId.equals(testCaseIdAnnotation.value()));
  }

  private static Predicate<IMethodInstance> getBugExecutionScopePredicate(BugExecutionScope scope,
                                                                          List<String> casesWithBugs) {
    return switch (scope) {
      case EXCLUDE_TESTS_WITH_BUGS -> methodInstance -> {
        TmsLink testCaseIdAnnotation = TestUtils.getTestAnnotation(methodInstance.getMethod(), TmsLink.class);
        return Objects.isNull(testCaseIdAnnotation)  // for Test Data Setup, when test has no TmsLink annotation
            || isTestEnabled(testCaseIdAnnotation, casesWithBugs);
      };
      case TESTS_WITH_BUGS -> methodInstance ->
          !isTestEnabled(TestUtils.getTestAnnotation(methodInstance.getMethod(), TmsLink.class), casesWithBugs);
      case ALL_TESTS -> methodInstance -> true;
    };
  }

  private static BugExecutionScope bugExecutionScope() {
    return CONFIG.bugExecutionScope();
  }

  private static boolean isJiraEnabled() {
    return StringUtils.isNotBlank(CONFIG.jiraUrl())
        && StringUtils.isNotBlank(CONFIG.jiraToken())
        && StringUtils.isNotBlank(CONFIG.jiraBugQuery())
        && StringUtils.isNotBlank(CONFIG.jiraBugMarker());
  }
}
