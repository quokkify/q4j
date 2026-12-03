package dev.quokkify.test;

import java.util.List;

import dev.quokkify.annotation.Sequential;
import dev.quokkify.persistence.PersistenceConfigurationFactory;
import dev.quokkify.provider.PersistenceItemProvider;
import dev.quokkify.service.DatabaseService;

import io.qameta.allure.TmsLink;
import org.assertj.core.api.Assertions;
import org.hibernate.jpa.HibernatePersistenceConfiguration;
import org.testng.annotations.Test;

public class ConnectionProviderTest extends BaseDatabaseTest {

  private static final List<String> sequences = List.of(
      "Configuring connection pool [Agroal]",
      "Pool: AgroalConnectionProvider"
  );

  @TmsLink("SQL_DATABASE_CONNECTION_PROVIDER_ID_1")
  @Test(description = "Check connection via Xml")
  @Sequential
  public void checkAgroalProviderViaXml() {
    TestLogAppender appender = withLogging(() -> DatabaseService.getInstance().createSqlQuery("hsql"));
    Assertions.assertThat(appender.getCombinedLog())
        .as("Combined log should contain both lines")
        .contains(sequences);
  }

  @TmsLink("SQL_DATABASE_CONNECTION_PROVIDER_ID_2")
  @Test(description = "Check connection via Provider")
  @Sequential
  public void checkAgroalProviderViaPersistenceProvider() {
    HibernatePersistenceConfiguration configuration = PersistenceItemProvider.getPersistenceConfiguration(getStage());
    TestLogAppender appender = withLogging(() -> DatabaseService.getInstance().createSqlQuery(configuration));
    Assertions.assertThat(appender.getCombinedLog())
        .as("Combined log should contain both lines")
        .contains(sequences);
  }

  @TmsLink("SQL_DATABASE_CONNECTION_PROVIDER_ID_3")
  @Test(description = "Check connection via PersistenceConfigurationFactory")
  @Sequential
  public void checkAgroalProviderViaPersistenceConfigurationFactory() {
    HibernatePersistenceConfiguration configuration = PersistenceConfigurationFactory.create("test", getH2Properties());
    TestLogAppender appender = withLogging(() -> DatabaseService.getInstance().createSqlQuery(configuration));
    Assertions.assertThat(appender.getCombinedLog())
        .as("Combined log should contain both lines")
        .contains(sequences);
  }

  private static TestLogAppender withLogging(Runnable testLogic) {
    return withLogging("org.hibernate.orm.connections.pooling", testLogic);
  }
}
