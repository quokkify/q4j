# Q4J Jira TestNG

TestNG integration for Q4J Jira workflows.

## Installation

Add the module from [Maven Central](https://central.sonatype.com/artifact/dev.quokkify/jira-testng):

<!-- x-release-please-start-version -->

```kotlin
dependencies {
    testImplementation("dev.quokkify:jira-testng:0.18.1")
}
```

<!-- x-release-please-end -->

## Running tests by known bugs

`BugTrackerListener` reads the cases with open bugs from Jira and matches them with `@TmsLink`. `BUG_EXECUTION_SCOPE` selects what runs:

| Value                     | Tests that run                                                          |
| ------------------------- | ----------------------------------------------------------------------- |
| `ALL_TESTS` (default)     | All tests                                                               |
| `EXCLUDE_TESTS_WITH_BUGS` | All tests except those with bugs and the tests that depend on them      |
| `TESTS_WITH_BUGS`         | Tests with bugs, the tests they depend on, and tests without `@TmsLink` |

A test with `ignoreMissingDependencies = true` runs without the excluded tests it depends on.

See the [Q4J module catalog](../../../README.md) for the complete list of modules and common setups.
