# common-utils/awaitility

Fluent wrapper around Awaitility for polling assertions and conditions in tests, with preset timeout and interval constants.

## Installation

Add the module from [Maven Central](https://central.sonatype.com/artifact/dev.quokkify/awaitility):

<!-- x-release-please-start-version -->

```kotlin
dependencies {
    testImplementation("dev.quokkify:awaitility:0.17.1")
}
```

<!-- x-release-please-end -->

## Usage

Poll until an AssertJ assertion passes (60s timeout, 5s poll):

```java
Waiter.awaitAssertion(() -> assertThat(order.getStatus()).isEqualTo("CONFIRMED"));
```

Quick check with a custom timeout (500ms poll):

```java
Waiter.awaitQuickAssertion(() -> assertTrue(cache.containsKey("session-123")), Duration.ofSeconds(10));
```

Wait for a supplier value to match a Hamcrest matcher — using `Duration` directly:

```java
Waiter.awaitCondition(
        () -> fetchJobStatus(),
        Matchers.equalTo("COMPLETED"),
        "Job never reached COMPLETED",
        Duration.ofSeconds(30),
        Duration.ofMillis(1000)
);
```

Assert a flag never flips to true (e.g. no error popup appears for 10 seconds):

```java
Waiter.assertNeverTrue(
        () -> errorPopup.isDisplayed(),
        Duration.ofSeconds(10),
        Duration.ofMillis(500),
        "Error popup appeared unexpectedly"
);
```

Assert a condition holds true for the full window (e.g. status stays ACTIVE):

```java
Waiter.assertAlwaysTrue(
        () -> "ACTIVE".equals(fetchStatus()),
        Duration.ofSeconds(30),
        Duration.ofMillis(1000),
        "Status dropped from ACTIVE before expected"
);
```

## Key API

| Method                                                          | Timeout | Poll    | Notes                                    |
| --------------------------------------------------------------- | ------- | ------- | ---------------------------------------- |
| `awaitAssertion(assertion)`                                     | 60s     | 5s      | AssertJ / TestNG assertion               |
| `awaitQuickAssertion(assertion)`                                | 5s      | 500ms   | fast path, no overrides                  |
| `awaitQuickAssertion(assertion, timeout)`                       | custom  | 500ms   | custom `Duration` timeout                |
| `awaitCondition(callable, message, timeout, interval)`          | custom  | custom  | boolean `Callable`; accepts `Duration`   |
| `awaitCondition(supplier, matcher, message, timeout, interval)` | custom  | custom  | Hamcrest `Matcher`; accepts `Duration`   |
| `awaitConditionWithAction(condition, action, message)`          | default | default | runs `action` each tick                  |
| `threadSleep(millis)`                                           | —       | —       | safe sleep, handles interrupt            |
| `waitForNextSecond()`                                           | —       | —       | waits until clock ticks                  |
| `assertNeverTrue(condition, timeout, interval, message)`        | custom  | custom  | fails if condition ever becomes `true`   |
| `assertNeverTrue(condition, message)`                           | 60s     | 1s      | short form with defaults                 |
| `assertAlwaysTrue(condition, timeout, interval, message)`       | custom  | custom  | fails if condition ever drops to `false` |
| `assertAlwaysTrue(condition, message)`                          | 60s     | 1s      | short form with defaults                 |
