# TestNG 7.13.0 Adoption Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move Q4J to TestNG 7.13.0 without duplicate runs, and make the case filters keep test dependencies.

**Architecture:** The catalog version changes in one line. Suite generation lists each method name once. Two new helpers in `TestUtils` ask TestNG which methods cannot run without the filtered ones, and the three filtering listeners use them.

**Tech Stack:** Java 21, Gradle, TestNG 7.13.0, AssertJ, Mockito, Allure.

**Spec:** `docs/superpowers/specs/2026-12-28-testng-7-13-adoption-design.md`

## Global Constraints

- Only new public API: `TestUtils.withDependencies` and `TestUtils.withoutDependents`, both `(Collection<ITestNGMethod> selected, Collection<ITestNGMethod> available)`.
- `Objects.isNull` / `Objects.nonNull` instead of `== null` / `!= null` in new code.
- Do not edit `CHANGELOG.md` or existing files under `docs/superpowers/`.
- Nested TestNG runs in tests keep fixture methods `enabled = false` and enable them with an `IAnnotationTransformer`.
- Markdown passes `npx prettier --check`.

## Review Focus

- A dependency reached through two levels, or through `dependsOnGroups`, is kept. Task 2, `keepsTransitiveDependencies`.
- A dependency cycle does not hang the helper. Task 2, `dependencyCycleTerminates`.
- A data-driven test kept only as a dependency leaves no result either. Task 3, `dependencyKeptForSelectedTestIsNotReported`.
- A test linked to two cases, one of them selected, is still reported for both, as before. Existing `TmsListenerTest`.
- A test without `@TmsLink` that depends on an excluded test is excluded too. Task 4, `dependentsOfTestsWithBugsAreExcluded`.

---

### Task 1: Version and unique includes

**Files:** `gradle/libs.versions.toml`, `testng-extensions/.../lifecycle/SuiteListener.java`, `testng-extensions/.../extension/SingleGroupListener.java`; test `testng-extensions/src/test/java/dev/quokkify/test/OverloadedTestMethodsTest.java`.

- [ ] Set `testng = "7.13.0"`.
- [ ] Write `suiteListenerRunsEachOverloadOnce` and `singleGroupListenerRunsEachOverloadOnce`: a nested run of a class with `overloaded()` and a one-row data-driven `overloaded(String)` executes exactly `["overloaded()", "overloaded(row)"]`.
- [ ] Run `./gradlew :testng-extensions:test --tests '*OverloadedTestMethodsTest'`; expect both to fail with duplicates.
- [ ] In `getXmlIncludeTests` and `convertMethodsToIncludes`, map to names, `distinct()`, then create the includes.
- [ ] Run again; expect PASS.

### Task 2: Dependency helper and `CustomCasesInterceptor`

**Files:** `testng-extensions/.../util/TestUtils.java`, `testng-extensions/.../extension/CustomCasesInterceptor.java`, `testng-extensions/README.md`; tests `CustomCasesInterceptorTest`, `CustomCasesInterceptorDependenciesTest`.

**Produces:** `public static Set<ITestNGMethod> withDependencies(Collection<ITestNGMethod> selected, Collection<ITestNGMethod> available)` and `withoutDependents` with the same parameters.

- [ ] Write `keepsTransitiveDependencies` (nested run, case of the last test in a group and method chain selected: the chain runs, an unrelated test does not) and `dependencyCycleTerminates` (two groups that depend on each other).
- [ ] Run; expect a compile failure, then the abort with `TestNGException`.
- [ ] Implement the walk with a visited set; add package-private `static List<IMethodInstance> filter(List<IMethodInstance>, List<String>)` and call it from `intercept`.
- [ ] Run; expect PASS. Update the README row of `CustomCasesInterceptor`.

### Task 3: `TmsListener`

**Files:** `integrations/tms/testng/.../TmsListener.java`, `integrations/tms/testng/README.md`; test `TmsListenerTestNgRunTest`.

**Consumes:** `TestUtils.withDependencies`.

- [ ] Write `dependencyKeptForSelectedTestIsNotReported` (system selects only case `2`; data-driven dependency with case `1` runs, only `2=PASSED` is reported) and `emptyDataProviderIsReportedAsSkipped` (one `SKIPPED` result, first comment line `1 invocation: 1 skipped`).
- [ ] Run; expect the first to fail with `TestNGException`, the second to pass on 7.13.
- [ ] Keep dependencies in `intercept`, remember methods kept only as dependencies, skip them in `reportResult`, forget them in `onExecutionFinish`. Change the version named in the class Javadoc.
- [ ] Run; expect PASS. Document both behaviours in the README.

### Task 4: `BugTrackerListener`

**Files:** `integrations/jira/testng/.../BugTrackerListener.java`; create the module's test resources and `BugTrackerListenerTest`.

**Consumes:** `TestUtils.withDependencies`, `TestUtils.withoutDependents`.

- [ ] Write `dependentsOfTestsWithBugsAreExcluded` and `dependenciesOfTestsWithBugsAreKept` against package-private `static List<IMethodInstance> filterByBugs(List<IMethodInstance>, BugExecutionScope, List<String>)`.
- [ ] Run; expect a compile failure. Implement; log excluded dependents at `INFO`. Run; expect PASS.

### Task 5: Teardown guards

**Files:** `data-utils/sql/src/test/java/dev/quokkify/test/{DatabaseSqlTest,SqlConverterTest}.java`, `data-utils/sql/README.md`.

- [ ] Close `databaseSteps` only when it is not null, in both tests and in the README example.
- [ ] Run `:data-utils:sql:compileTestJava` and the H2-based tests.

### Task 6: Checks, review, PR

- [ ] `check` for the changed modules, `javadoc`, `compileTestJava` for all modules, Prettier, `git diff --check`.
- [ ] Review of the whole branch by a separate reviewer; fix the findings.
- [ ] Commit, push `deps/testng-7.13.0`, open the PR into `dev`.
