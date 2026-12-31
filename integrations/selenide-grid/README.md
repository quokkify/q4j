# Q4J Selenide Grid

Selenium Grid support for Q4J Selenide tests.

## Installation

Add the module from [Maven Central](https://central.sonatype.com/artifact/dev.quokkify/selenide-grid):

<!-- x-release-please-start-version -->

```kotlin
dependencies {
    testImplementation("dev.quokkify:selenide-grid:0.18.1")
}
```

<!-- x-release-please-end -->

## WebKit

The local grid can also run tests on WebKitGTK, the engine behind Safari. It is off by default. The browser image comes
from [`quokkify/selenium-webkitgtk`](https://github.com/quokkify/selenium-webkitgtk); its README describes what the image
does and how it differs from Safari.

### Run

```bash
env -u CI ./tools/environment/scripts/infra/stop_app.sh web
```

```bash
env -u CI GRID_WEBKITGTK_ENABLE=true ./tools/environment/scripts/infra/run_app.sh web
```

```bash
set -a; source tools/environment/.selenium-grid.env; source tools/environment/.nginx.env; set +a
./gradlew :integrations:selenide-grid:webKitGridTest
```

Stop a running grid before you change the flag: the node reads its configuration only at startup.

### Use it in tests

```java
Browser.setDefaultConfigurations();
Browser.setRemoteDefaultConfiguration();
Configuration.browser = "safari";
Configuration.headless = false; // Selenide rejects headless mode for Safari
```

There is no CDP, so `FileDownloadMode.CDP`, CDP network interception and mobile emulation do not work.
`FileDownloadMode.FOLDER` and the WebDriver proxy capability do. An editable element inside another editable element, such
as `<td contenteditable>` in `<table contenteditable>`, cannot take focus, so `setValue` fails on it. Safari has the same
rule.

### How local Safari differs

Checked with Safari 26.5.2 and Selenide 7.19.3. The page behaves the same, the differences come from `safaridriver`:

| Safari                                                 | Effect in Selenide                                                |
| ------------------------------------------------------ | ----------------------------------------------------------------- |
| returns window handles in random order                 | `switchTo().window(1)` is flaky, switch by title instead          |
| returns tag names in upper case                        | `setSelected` fails on checkboxes and radio buttons               |
| returns text with raw whitespace                       | `text()` needs trimming, `exactText` and `text` conditions work   |
| returns text of hidden elements                        | hidden rows match filters that read `getText()`                   |
| ignores typing into the nested editable elements above | `setValue` clears the element and types nothing, without an error |
| cannot change the download folder                      | `FileDownloadMode.FOLDER` does not work, `HTTPGET` does           |
| runs one session at a time                             | set `TEST_THREAD_COUNT=1`                                         |

See the [Q4J module catalog](../../README.md) for the complete list of modules and common setups.
