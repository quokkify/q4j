# TestNG 7.13.0 adoption — design

## Intent

Move Q4J from TestNG 7.12.0 to 7.13.0, fix what the new version breaks in our listeners, and use the new API
where it closes a defect we could not close before.

## Evidence

Measured by running the Q4J listeners against both TestNG jars. Source of the version changes: the
[7.13.0 changelog](https://github.com/testng-team/testng/blob/v7.13.0/CHANGELOG.md).

| Case                                                          | 7.12.0                  | 7.13.0                    |
| ------------------------------------------------------------- | ----------------------- | ------------------------- |
| Overloaded test through `SuiteListener`/`SingleGroupListener` | each overload runs once | each overload runs twice  |
| Case filter drops a test another selected test depends on     | whole run aborts        | whole run aborts          |
| `upstreamDependencies()` inside `IMethodInterceptor`          | always empty            | the declared dependencies |
| Empty data provider under `TmsListener`                       | no TMS result           | one `SKIPPED` result      |
| Test and configuration retries                                | same                    | same                      |

The abort is reachable with default settings: TestRail's default rules drop cases that already passed, so a
re-run of a failed test whose dependency passed earlier stops with a `TestNGException`.

## Goals

- `testng = "7.13.0"` in the version catalog.
- A test method name is listed once per generated class, so an overload runs once.
- `CustomCasesInterceptor`, `TmsListener` and `BugTrackerListener` (`TESTS_WITH_BUGS`) keep the tests that the
  selected tests depend on, directly or transitively.
- `TmsListener` does not report a test it kept only as a dependency.
- `BugTrackerListener` (`EXCLUDE_TESTS_WITH_BUGS`) also excludes tests that depend on an excluded one.
- Teardown methods and the SQL README example survive a setup that did not run. Since 7.13 an `alwaysRun`
  `@Before*` method is skipped after an earlier configuration failure, while an `alwaysRun` `@After*` still runs.
- Null checks where TestNG 7.13 marks its API `@Nullable` (`ConstructorOrMethod.getMethod()`,
  `ITestResult.getTestContext()`, attributes). SpotBugs reads the annotations and fails the build without them.
- The `SKIPPED` result of an empty data provider is pinned by a test and documented.

## Non-goals

- Rewriting `SuiteListener`. It loses inherited tests and classes with a class-level `@Test`, and fails when one
  class is in two `<test>` tags. Both versions behave the same; this is the next piece of work.
- Overloads where only one method is `@Sequential`: TestNG selects by name, so both blocks run both, as before.
- The literal `%n` in the `RetryChecker` log message.
- `IParameterResolver`, configuration `priority()`, `Stream` data providers: nothing of ours to replace.

## Approaches

1. **Upgrade plus targeted fixes (chosen by the owner).** Small diff; each fix has its own regression test.
2. **Rewrite `SuiteListener` in the same change** and leave test selection to TestNG. Closes its older defects
   too, but changes `protected` methods that consumers may override and hides upgrade regressions in a large diff.
3. **Version only.** Rejected: overloaded tests of consumers would silently run twice.

## Design

- `TestUtils.withDependencies(Collection<ITestNGMethod>)` returns the given methods and everything they depend
  on. It is the only new public method and serves both directions: selection keeps the returned methods,
  exclusion drops a test whose returned set contains an excluded one.
- `TmsListener` remembers the decision made in `intercept` instead of asking the provider again on every result:
  the TestRail rules answer differently once a result has been reported.
- With an older TestNG on the classpath `upstreamDependencies()` is empty and the filters behave as today.
