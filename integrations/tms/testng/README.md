# Q4J TMS TestNG

The single TestNG entry point, `TmsListener`, that reports results to the one configured test management system (TMS) provider. The provider contract lives in [`tms-core`](../core/README.md).

## Installation

Add this module together with exactly one provider. For TestPlanIt:

<!-- x-release-please-start-version -->

```kotlin
dependencies {
    testImplementation("dev.quokkify:tms-testng:0.18.1")
    testImplementation("dev.quokkify:testplanit:0.18.1")
}
```

<!-- x-release-please-end -->

For TestRail, add only `dev.quokkify:testrail-testng`; it brings `tms-testng`.

Register the listener in `META-INF/services/org.testng.ITestNGListener` of the test project. Providers never register it themselves:

```text
dev.quokkify.tms.listeners.TmsListener
```

## One provider per project

A test project connects exactly one TMS provider (`testplanit` or `testrail-testng`).

- Build time: every provider publishes the Gradle capability `dev.quokkify:tms-provider`, so a second provider fails dependency resolution.
- Run time: `TestManagementSystems.resolve()` throws `TmsConfigurationException` when more than one provider is on the classpath, before any test runs.
- No provider, or a provider that is not configured: one `WARN` and reporting does nothing. Set `TMS_REQUIRED=true` to fail the run instead.

There is no selection key. The provider on the classpath is the selection.

## Linking tests to cases

Case ids come only from Allure `@TmsLink`. The annotation is repeatable, and a method-level link wins over a class-level one:

```java
@TmsLink("42")
@TmsLink("43")
@Test
public void userCanLogIn() { }
```

Tests without `@TmsLink` run but are not reported. Link values are plain case ids of the connected system. To render them as URLs in Allure, set `allure.link.tms.pattern` in `allure.properties`, for example `allure.link.tms.pattern=https://tms.example.com/cases/{}`.

## Repeated tests

A method that runs several times in one execution (data provider rows, `invocationCount`, also with `threadPoolSize`) produces one result per linked case, not one per invocation. The worst status wins (`FAILED` > `SKIPPED` > `PASSED`) and `elapsed` is the sum of the invocations. The result is reported when the test class finishes; the end of the `<test>` and of the execution are fallbacks, so nothing is lost when a run is interrupted.

The comment is a summary line (`1 invocation: ...` or `N invocations: ...`) followed by one line per non-passed invocation, with its parameters. A failure tolerated by `successPercentage` is a `PASSED` invocation that keeps its message in a `PASSED` line:

```text
3 invocations: 2 failed, 1 passed
[1] FAILED (row-1, false): row-1 failed
[2] FAILED (row-2, false): row-2 failed
```

A data provider that returns no rows produces one `SKIPPED` result, because TestNG 7.13 and later skip such a test.

## Tests that depend on other tests

The provider can narrow a run to part of the cases. When that leaves a selected test without the tests of a `dependsOnMethods` or `dependsOnGroups` value, the listener keeps all the tests it depends on, directly or transitively. A test kept only for that reason runs, but is not reported. If it fails, TestNG skips the selected test, and that test is reported as `SKIPPED`.

When a part of a group stays selected, a test that depends on the group runs with that part.

## Configuration

| Key            | Default | Description                                                          |
| -------------- | ------- | -------------------------------------------------------------------- |
| `TMS_REQUIRED` | `false` | `true` fails the run when no configured provider is on the classpath |

Values are read from system properties, environment variables or `tms-config.properties` on the classpath.

Excluded methods that are disabled, or that have a ticket comment from a `TicketSource`, are reported as `BLOCKED`; the ticket comment wins over the "disabled" comment.

## Migrating from TestRail listeners

- Replace `TestStatusTestRailListener`, `AddDisabledTestsToTestRailListener` and `TestRailInterceptor` with `dev.quokkify.tms.listeners.TmsListener`. The legacy listeners are removed.
- Switch the Jira ticket-source module to `jira-tms`, and move custom `TicketSource` implementations to the `dev.quokkify.tms.tickets` package.
- Annotations stay as they are. Under `TmsListener`, tests without `@TmsLink` run but are not reported; previously `TestRailInterceptor` skipped them.

Moving a project from one TMS to another is one change: swap the provider dependency, rewrite `@TmsLink` values with a mapping table, and change `allure.link.tms.pattern`.

See the [Q4J module catalog](../../../README.md) for the complete list of modules and common setups.
