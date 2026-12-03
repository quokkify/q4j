package dev.quokkify.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.persistence.Persistence;
import jakarta.persistence.PersistenceConfiguration;

/**
 * Singleton service for work with databases.
 */
public class DatabaseService {

  private static volatile DatabaseService instance;
  private final Map<String, SqlFactory> sqlQueryFactories = new ConcurrentHashMap<>();

  private DatabaseService() {
  }

  public static DatabaseService getInstance() {
    DatabaseService localInstance = instance;
    if (localInstance == null) {
      synchronized (DatabaseService.class) {
        localInstance = instance;
        if (localInstance == null) {
          instance = new DatabaseService();
        }
      }
    }
    return instance;
  }

  /**
   * Create {@link SqlFactory} for work with SQL databases.
   *
   * @param persistenceName name of persistence
   * @return {@link SqlFactory}
   */
  public SqlFactory createSqlQuery(String persistenceName) {
    return sqlQueryFactories.computeIfAbsent(persistenceName,
        name -> new SqlFactory(Persistence.createEntityManagerFactory(name)));
  }

  /**
   * Create {@link SqlFactory} for work with SQL databases. An already used persistence name returns the cached
   * factory and ignores the new configuration.
   *
   * @param configuration persistence configuration
   * @return {@link SqlFactory}
   */
  public SqlFactory createSqlQuery(PersistenceConfiguration configuration) {
    return sqlQueryFactories.computeIfAbsent(configuration.name(),
        name -> new SqlFactory(configuration.createEntityManagerFactory()));
  }
}
