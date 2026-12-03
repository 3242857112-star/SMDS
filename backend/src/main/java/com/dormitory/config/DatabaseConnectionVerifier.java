package com.dormitory.config;

import java.sql.Connection;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** Validates the explicit database name; only db-check performs a read-only query. */
@Component
@Profile({"db", "prod", "db-check"})
public class DatabaseConnectionVerifier implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DatabaseConnectionVerifier.class);
    private final DataSource dataSource;
    private final Environment environment;

    public DatabaseConnectionVerifier(DataSource dataSource,
                                      @Value("${DB_NAME}") String databaseName,
                                      Environment environment) {
        if (databaseName.isBlank() || !databaseName.matches("[A-Za-z0-9_]+")) {
            throw new IllegalArgumentException("DB_NAME must explicitly name a local or deployment database.");
        }
        this.dataSource = dataSource;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!environment.acceptsProfiles(Profiles.of("db-check"))) {
            return;
        }
        try (Connection connection = dataSource.getConnection();
             var statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT 1, DATABASE(), @@character_set_database")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new IllegalStateException("Unexpected database verification result");
            }
            log.info("DATABASE_CHECK_OK database={} charset={}", result.getString(2), result.getString(3));
        } catch (Exception exception) {
            throw new IllegalStateException("DATABASE_CHECK_FAILED: check MySQL service, database existence and DB_* credentials. Sensitive connection details omitted.");
        }
    }
}
