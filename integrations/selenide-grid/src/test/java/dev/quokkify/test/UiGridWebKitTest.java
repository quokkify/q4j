package dev.quokkify.test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.imageio.ImageIO;

import dev.quokkify.service.Browser;

import com.codeborne.selenide.Browsers;
import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.DownloadOptions;
import com.codeborne.selenide.FileDownloadMode;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.codeborne.selenide.WebDriverRunner;
import org.assertj.core.api.Assertions;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.HasCapabilities;
import org.openqa.selenium.OutputType;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import static com.codeborne.selenide.Selectors.byText;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.files.FileFilters.withName;

public class UiGridWebKitTest {
  private static final String PAGE = "/webkit/";
  private static final String DOWNLOAD_PAGE = "/uploads/";
  private static final String FILE_NAME = "hello_grid_world.txt";
  private static final String FILE_CONTENT = "Hello, Selenium Grid!";
  private static final int PARALLEL_SESSIONS = 3;
  private static final int PAGE_COLOR = 0xFFABCDEF;

  private final Set<String> parallelSessionIds = ConcurrentHashMap.newKeySet();
  private final CyclicBarrier allSessionsOpen = new CyclicBarrier(PARALLEL_SESSIONS);

  @BeforeClass(alwaysRun = true)
  public void configureBrowser() {
    Browser.setDefaultConfigurations();
    Browser.setRemoteDefaultConfiguration();
    Configuration.browser = Browsers.SAFARI;
    Configuration.headless = false;
    Configuration.baseUrl = environment("DOWNLOAD_BROWSER_BASE_URL", "http://localhost");
  }

  @AfterMethod(alwaysRun = true)
  public void closeWebDriver() {
    Selenide.closeWebDriver();
  }

  @Test(description = "Session runs on WebKitGTK rather than on another grid browser")
  public void testEngine() {
    Selenide.open(PAGE);

    Assertions.assertThat(((HasCapabilities) WebDriverRunner.getWebDriver()).getCapabilities().getBrowserName())
        .isEqualTo("MiniBrowser");
    Assertions.assertThat(Selenide.getUserAgent())
        .contains("AppleWebKit/605.1.15", "Safari/")
        .doesNotContain("Chrome");
  }

  @Test(description = "Type, select, click and wait for a delayed result")
  public void testForm() {
    Selenide.open(PAGE);

    $("#name").setValue("Селенид");
    $("#plan").selectOptionByValue("pro");
    $("#greet").click();

    $("#greeting").shouldHave(Condition.exactText("Hello, Селенид (pro)"));
  }

  @Test(description = "Hover opens a CSS menu")
  public void testHover() {
    Selenide.open(PAGE);
    SelenideElement item = $(byText("Hidden item")).shouldNotBe(Condition.visible);

    $("#menu").hover();

    item.shouldBe(Condition.visible);
  }

  @Test(description = "Confirm dialog is accepted")
  public void testConfirm() {
    Selenide.open(PAGE);

    $("#ask").click();
    Assertions.assertThat(Selenide.confirm()).isEqualTo("Continue?");

    $("#answer").shouldHave(Condition.exactText("yes"));
  }

  @Test(description = "Link opens a second tab and the first one stays usable")
  public void testNewTab() {
    Selenide.open(PAGE);

    $("#tab").click();
    Selenide.switchTo().window("Test::uploads");
    $("h1").shouldHave(Condition.exactText("File uploads"));
    Selenide.closeWindow();
    Selenide.switchTo().window("Test::webkit");

    $("h1").shouldHave(Condition.exactText("WebKit"));
  }

  @Test(description = "Cookie is set and read back")
  public void testCookie() {
    Selenide.open(PAGE);

    WebDriverRunner.getWebDriver().manage().addCookie(new Cookie("session", "42"));

    Assertions.assertThat(WebDriverRunner.getWebDriver().manage().getCookieNamed("session").getValue())
        .isEqualTo("42");
  }

  @Test(description = "Local file is uploaded to the remote browser")
  public void testUpload() throws IOException {
    Path file = Files.createTempDirectory("webkit").resolve("привет.txt");
    Files.writeString(file, "Привет, WebKit");
    Selenide.open(PAGE);

    $("#file").uploadFile(file.toFile());

    $("#file-content").shouldHave(Condition.exactText("привет.txt: Привет, WebKit"));
  }

  @Test(description = "File is downloaded from the browser through Selenium Grid")
  public void testFolderDownload() {
    Selenide.open(DOWNLOAD_PAGE);

    assertDownloaded($(byText("Download me"))
        .download(DownloadOptions.using(FileDownloadMode.FOLDER).withFilter(withName(FILE_NAME))));
  }

  @Test(description = "Regression: an unfinished download is not returned as an empty file")
  public void testSlowFolderDownload() {
    Selenide.open(PAGE);

    File file = $("#slow").download(DownloadOptions.using(FileDownloadMode.FOLDER)
        .withFilter(withName("slow.txt"))
        .withTimeout(Duration.ofSeconds(20)));

    Assertions.assertThat(file).content().startsWith("line 001").endsWith("the end\n");
  }

  @Test(description = "File is downloaded with a direct HTTP request")
  public void testHttpDownload() {
    Selenide.open(DOWNLOAD_PAGE);
    SelenideElement link = $(byText("Download me"));
    Selenide.executeJavaScript(
        "arguments[0].href = arguments[1]",
        link,
        environment("DOWNLOAD_HTTP_BASE_URL", "http://localhost") + DOWNLOAD_PAGE + "files/" + FILE_NAME);

    assertDownloaded(link.download(DownloadOptions.using(FileDownloadMode.HTTPGET).withFilter(withName(FILE_NAME))));
  }

  @Test(description = "Screenshot contains the rendered page")
  public void testScreenshot() {
    Selenide.open(PAGE);

    // The first screenshot of a fresh browser can be taken before the page is painted.
    Selenide.Wait().until(driver -> takeScreenshot().getRGB(0, 0) == PAGE_COLOR);

    Assertions.assertThat(takeScreenshot().getWidth()).isGreaterThan(1000);
  }

  @Test(
      description = "Parallel sessions are open at the same time, each in its own browser",
      threadPoolSize = PARALLEL_SESSIONS,
      invocationCount = PARALLEL_SESSIONS)
  public void testParallelSessions() throws InterruptedException, BrokenBarrierException, TimeoutException {
    Selenide.open(PAGE);
    allSessionsOpen.await(1, TimeUnit.MINUTES);

    $("#name").setValue(Thread.currentThread().getName());
    $("#name").shouldHave(Condition.exactValue(Thread.currentThread().getName()));

    Assertions.assertThat(parallelSessionIds.add(Selenide.sessionId().toString())).isTrue();
  }

  private static BufferedImage takeScreenshot() {
    try {
      return Objects.requireNonNull(ImageIO.read(new ByteArrayInputStream(Selenide.screenshot(OutputType.BYTES))));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void assertDownloaded(File file) {
    Assertions.assertThat(file)
        .hasName(FILE_NAME)
        .content()
        .isEqualToIgnoringNewLines(FILE_CONTENT);
  }

  private static String environment(String name, String defaultValue) {
    return System.getenv().getOrDefault(name, defaultValue);
  }
}
