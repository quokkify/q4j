package dev.quokkify.test;

import java.util.UUID;

import dev.quokkify.persistence.PersistenceConfigurationFactory;
import dev.quokkify.service.DatabaseService;
import dev.quokkify.steps.SqlDatabaseSteps;

import org.assertj.core.api.Assertions;
import org.example.entity.ConsumerEntity;
import org.example.entity.QConsumerEntity;
import org.testng.annotations.Test;

public class ConsumerEntityDiscoveryTest extends BaseDatabaseTest {

  @Test(description = "Regression guard: entities outside dev.quokkify are discovered via PersistenceConfiguration")
  public void checkConsumerEntityViaPersistenceConfiguration() {
    SqlDatabaseSteps steps = new SqlDatabaseSteps(DatabaseService.getInstance().createSqlQuery(
        PersistenceConfigurationFactory.create("consumer-cfg-" + UUID.randomUUID(), getH2Properties())));
    try {
      steps.save(new ConsumerEntity("acme"));
      QConsumerEntity entity = QConsumerEntity.consumerEntity;
      ConsumerEntity found = steps.selectDsl(entity).where(entity.name.eq("acme")).fetchFirst();
      Assertions.assertThat(found).isNotNull();
    } finally {
      steps.closeConnection();
    }
  }
}
