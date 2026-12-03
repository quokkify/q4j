package dev.quokkify.provider;

import java.util.Objects;

import dev.quokkify.persistence.PersistenceConfigurationFactory;

import org.hibernate.jpa.HibernatePersistenceConfiguration;

/**
 * Provider for getting persistence configuration.
 */
public class PersistenceItemProvider {

  private PersistenceItemProvider() {
  }

  /**
   * Build a persistence configuration for a stage on every call.
   *
   * @param databaseStage database stage
   * @return configuration built from the stage project name and persistence properties
   */
  public static HibernatePersistenceConfiguration getPersistenceConfiguration(DatabaseStage databaseStage) {
    Objects.requireNonNull(databaseStage);
    return PersistenceConfigurationFactory.create(
        databaseStage.getProjectName(),
        PersistencePropertiesProvider.getPersistenceProperties(databaseStage)
    );
  }
}
