package dev.quokkify.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import dev.quokkify.entity.DatabaseTestUser;
import dev.quokkify.entity.DatabaseTestUserIdentity;
import dev.quokkify.entity.QDatabaseTestUser;
import dev.quokkify.entity.QDatabaseTestUserIdentity;
import dev.quokkify.persistence.PersistenceConfigurationFactory;
import dev.quokkify.provider.PersistenceUnitDecorator;
import dev.quokkify.provider.PersistenceXmlProvider;
import dev.quokkify.service.DatabaseService;
import dev.quokkify.service.SqlFactory;
import dev.quokkify.steps.DatabaseUserDbSteps;
import dev.quokkify.steps.SqlDatabaseSteps;

import com.querydsl.core.CloseableIterator;
import io.qameta.allure.Allure;
import io.qameta.allure.AllureExternalKey;
import io.qameta.allure.AllureLifecycle;
import io.qameta.allure.TmsLink;
import io.qameta.allure.model.Attachment;
import io.qameta.allure.model.StepResult;
import org.assertj.core.api.Assertions;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

public class DatabaseSqlTest extends BaseDatabaseTest {

  /**
   * Regression guard: the attachment tests run concurrently with each other, which used to lose
   * attachments while the global Allure lifecycle was swapped for a capturing one.
   */
  private static final int ATTACHMENT_CAPTURE_INVOCATIONS = 20;
  private static final int ATTACHMENT_CAPTURE_THREADS = 5;
  private static final String SQL_ATTACHMENT_NAME = "SQL query";
  private static final String ALLURE_RESULTS_DIRECTORY_PROPERTY = "allure.results.directory";
  private static final String DEFAULT_ALLURE_RESULTS_DIRECTORY = "allure-results";

  private final DatabaseTestUser expectedUser = new DatabaseTestUser("Fillip", "Otlip");
  private final DatabaseTestUser updatedUser = new DatabaseTestUser("Anton", "Baton");
  private final DatabaseTestUser deletedUser = new DatabaseTestUser("Big", "Bon");
  private final DatabaseTestUserIdentity expectedUserIdentity = new DatabaseTestUserIdentity("Agrip", "Tipitip");

  private SqlDatabaseSteps databaseSteps;

  @BeforeClass(alwaysRun = true)
  public void initResources() {
    SqlFactory query = DatabaseService.getInstance()
        .createSqlQuery(PersistenceConfigurationFactory.create(this.getClass().getSimpleName(), getH2Properties()));
    databaseSteps = new SqlDatabaseSteps(query);
    databaseSteps.save(Arrays.asList(expectedUser, updatedUser, deletedUser, expectedUserIdentity));
  }

  @AfterClass(alwaysRun = true)
  public void closeResources() {
    if (Objects.nonNull(databaseSteps)) {
      databaseSteps.closeConnection();
    }
  }

  @TmsLink("SQL_DATABASE_ID_1")
  @Test(description = "Check select record from database")
  public void checkSelect() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    List<DatabaseTestUser> actualUsers =
        databaseSteps.selectDsl(databaseTestUser).where(databaseTestUser.firstName.eq(expectedUser.getFirstName()))
            .fetch();
    Assertions.assertThat(actualUsers).usingRecursiveComparison()
        .isEqualTo(Collections.singleton(expectedUser));
  }

  @TmsLink("SQL_DATABASE_ID_2")
  @Test(description = "Check update record in database")
  public void checkUpdate() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    String newName = "Pop";
    DatabaseTestUser updatingUser = Objects.requireNonNull(databaseSteps.selectDsl(databaseTestUser)
        .where(databaseTestUser.firstName.eq(updatedUser.getFirstName())).fetchOne());
    updatingUser.setLastName(newName);
    databaseSteps.update(updatingUser);
    List<DatabaseTestUser> actualUser =
        databaseSteps.selectDsl(databaseTestUser).where(databaseTestUser.lastName.eq(newName)).fetch();
    Assertions.assertThat(actualUser).extracting(DatabaseTestUser::getLastName)
        .containsOnlyOnce(newName)
        .hasSize(1);
  }

  @TmsLink("SQL_DATABASE_ID_3")
  @Test(description = "Check insert record in to database")
  public void checkInsert() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    DatabaseTestUser insertedUser = new DatabaseTestUser("Agrip", "Tipitip");
    databaseSteps.save(insertedUser);
    List<DatabaseTestUser> actualUsers =
        databaseSteps.selectDsl(databaseTestUser).where(databaseTestUser.firstName.eq(insertedUser.getFirstName()))
            .fetch();
    Assertions.assertThat(actualUsers).usingRecursiveComparison()
        .isEqualTo(Collections.singleton(insertedUser));
  }

  @TmsLink("SQL_DATABASE_ID_4")
  @Test(description = "Check delete record from database")
  public void checkDelete() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    DatabaseTestUser deletingUser =
        databaseSteps.selectDsl(databaseTestUser).where(databaseTestUser.firstName.eq(deletedUser.getFirstName()))
            .fetchOne();
    databaseSteps.delete(deletingUser);
    DatabaseTestUser actualUser =
        databaseSteps.selectDsl(databaseTestUser).where(databaseTestUser.firstName.eq(deletedUser.getFirstName()))
            .fetchOne();
    Assertions.assertThat(actualUser).isNull();
  }

  @TmsLink("SQL_DATABASE_ID_5")
  @Test(description = "Check database steps and verification")
  public void checkDatabaseSteps() {
    DatabaseUserDbSteps databaseUserDbSteps = new DatabaseUserDbSteps(databaseSteps);
    DatabaseTestUser databaseTestUser = databaseUserDbSteps.getDatabaseTestUser(expectedUser);
    databaseUserDbSteps.verify()
        .verifyLastName(databaseTestUser, expectedUser);
  }

  @TmsLink("SQL_DATABASE_ID_6")
  @Test(description = "Check reading persistence.xml")
  public void checkReadingPersistenceXml() {
    PersistenceUnitDecorator hsql = PersistenceXmlProvider.getPersistenceUnit("hsql");
    Assertions.assertThat(hsql.getUserName()).isEqualTo("sa");
    Assertions.assertThat(hsql.getUserPassword()).isEqualTo("sa");
  }

  @TmsLink("SQL_DATABASE_ID_7")
  @Test(description = "Check select record from database")
  public void checkSelectViaIdentity() {
    QDatabaseTestUserIdentity databaseTestUser = QDatabaseTestUserIdentity.databaseTestUserIdentity;
    List<DatabaseTestUserIdentity> actualUsers =
        databaseSteps.selectDsl(databaseTestUser)
            .where(databaseTestUser.firstName.eq(expectedUserIdentity.getFirstName()))
            .fetch();
    Assertions.assertThat(actualUsers).usingRecursiveComparison()
        .isEqualTo(Collections.singleton(expectedUserIdentity));
  }

  @TmsLink("SQL_DATABASE_ID_8")
  @Test(description = "Check stream returns the same record as fetch")
  public void checkStream() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    List<DatabaseTestUser> actualUsers;
    try (Stream<DatabaseTestUser> stream = databaseSteps.selectDsl(databaseTestUser)
        .where(databaseTestUser.firstName.eq(expectedUser.getFirstName())).stream()) {
      actualUsers = stream.toList();
    }
    Assertions.assertThat(actualUsers).usingRecursiveComparison()
        .isEqualTo(Collections.singleton(expectedUser));
  }

  @TmsLink("SQL_DATABASE_ID_9")
  @Test(description = "Check iterate returns the same record as fetch")
  public void checkIterate() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    List<DatabaseTestUser> actualUsers = new ArrayList<>();
    try (CloseableIterator<DatabaseTestUser> iterator = databaseSteps.selectDsl(databaseTestUser)
        .where(databaseTestUser.firstName.eq(expectedUser.getFirstName())).iterate()) {
      iterator.forEachRemaining(actualUsers::add);
    }
    Assertions.assertThat(actualUsers).usingRecursiveComparison()
        .isEqualTo(Collections.singleton(expectedUser));
  }

  @TmsLink("SQL_DATABASE_ID_10")
  @Test(invocationCount = ATTACHMENT_CAPTURE_INVOCATIONS, threadPoolSize = ATTACHMENT_CAPTURE_THREADS,
      description = "Check fetch attaches executed sql to allure")
  public void checkFetchAttachesSql() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    List<String> attachments = captureSqlAttachments(() -> databaseSteps.selectDsl(databaseTestUser).fetch());
    Assertions.assertThat(attachments).singleElement().asString().containsIgnoringCase("from");
  }

  @TmsLink("SQL_DATABASE_ID_11")
  @Test(invocationCount = ATTACHMENT_CAPTURE_INVOCATIONS, threadPoolSize = ATTACHMENT_CAPTURE_THREADS,
      description = "Check stream attaches executed sql to allure")
  public void checkStreamAttachesSql() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    List<String> attachments = captureSqlAttachments(() -> {
      try (Stream<DatabaseTestUser> stream = databaseSteps.selectDsl(databaseTestUser).stream()) {
        stream.count();
      }
    });
    Assertions.assertThat(attachments).singleElement().asString().containsIgnoringCase("from");
  }

  @TmsLink("SQL_DATABASE_ID_12")
  @Test(invocationCount = ATTACHMENT_CAPTURE_INVOCATIONS, threadPoolSize = ATTACHMENT_CAPTURE_THREADS,
      description = "Check iterate attaches executed sql to allure")
  public void checkIterateAttachesSql() {
    QDatabaseTestUser databaseTestUser = QDatabaseTestUser.databaseTestUser;
    List<String> attachments = captureSqlAttachments(() -> {
      try (CloseableIterator<DatabaseTestUser> iterator = databaseSteps.selectDsl(databaseTestUser).iterate()) {
        iterator.forEachRemaining(user -> { });
      }
    });
    Assertions.assertThat(attachments).singleElement().asString().containsIgnoringCase("from");
  }

  /**
   * Runs the action inside a capturing step of the current test and returns the SQL attachments it produced.
   * The global lifecycle keeps one context per thread, so concurrent tests never see each other's steps.
   */
  private static List<String> captureSqlAttachments(Runnable action) {
    AllureLifecycle lifecycle = Allure.getLifecycle();
    Assertions.assertThat(lifecycle.getCurrentRootKey())
        .as("allure-testng must have started a test on this thread to capture its attachments").isPresent();
    AllureExternalKey stepKey = AllureExternalKey.random(DatabaseSqlTest.class);
    lifecycle.startStep(stepKey, new StepResult().setName("Capture SQL attachments"));
    List<Attachment> attachments = new ArrayList<>();
    try {
      action.run();
    } finally {
      lifecycle.updateStep(stepKey, step -> collectSqlAttachments(step, attachments));
      lifecycle.stopStep(stepKey);
    }
    return attachments.stream().map(DatabaseSqlTest::readAttachment).toList();
  }

  private static void collectSqlAttachments(StepResult step, List<Attachment> attachments) {
    step.getAttachments().stream().filter(attachment -> SQL_ATTACHMENT_NAME.equals(attachment.getName()))
        .forEach(attachments::add);
    step.getSteps().forEach(child -> collectSqlAttachments(child, attachments));
  }

  /**
   * Reads attachment content written by the global lifecycle; gradle/tests.gradle sets the results directory.
   */
  private static String readAttachment(Attachment attachment) {
    String resultsDirectoryName = System.getProperty(ALLURE_RESULTS_DIRECTORY_PROPERTY, DEFAULT_ALLURE_RESULTS_DIRECTORY);
    Path resultsDirectory = Path.of(resultsDirectoryName);
    Path source = resultsDirectory.resolve(attachment.getSource());
    try {
      return Files.readString(source, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read attachment " + source, e);
    }
  }
}
