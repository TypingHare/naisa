package com.naisa.config;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.List;

import jakarta.annotation.Priority;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.naisa.test.seed.DatabaseSeeder;

/**
 * Recreates and seeds the local test database during startup.
 *
 * <p>
 * This configuration is used only when the {@code test} profile is active.
 *
 * @author James Chen, Codex, Andrew Hsu, Codex
 */
@Configuration(proxyBeanMethods = false)
@Profile("test")
public class TestDatabaseConfiguration {
    private static final Logger LOGGER = LoggerFactory.getLogger(TestDatabaseConfiguration.class);
    private static final String POSTGRES_JDBC_PREFIX = "jdbc:postgresql://";

    /**
     * Replaces Spring Boot's default Flyway startup behavior with database recreation and
     * migration.
     *
     * The returned strategy performs the following steps: (1) recreates the test database by
     * forcibly dropping the existing database and creating a new one, and (2) executes all Flyway
     * migration files against the newly created database.
     *
     * <p>
     * PostgreSQL passwords should be stored in {@code .pgpass} for security. If the database
     * username differs from the operating system username, {@code spring.datasource.username} must
     * be set.
     *
     * <p>
     * If the port is missing from the database URL, it defaults to 5432.
     *
     * <p>
     * The URL must identify a local PostgreSQL host and name a database.
     *
     * @param username   the PostgreSQL username, or a blank value to use the driver's default
     * @param properties the datasource properties containing the test database URL
     * @return the strategy that recreates and migrates the test database
     * @author James Chen, Codex
     */
    @Bean
    private FlywayMigrationStrategy testDatabaseMigrationStrategy(
        @Value("${spring.datasource.username:}") final String username,
        final DataSourceProperties properties
    ) {
        return flyway -> {
            final String url = properties.getUrl();
            if (url == null || !url.startsWith(POSTGRES_JDBC_PREFIX)) {
                throw new IllegalArgumentException(
                    "Set spring.datasource.url to a PostgreSQL JDBC URL."
                );
            }

            final URI uri = URI.create(url.substring("jdbc:".length()));
            final String host = uri.getHost();
            if (!"localhost".equalsIgnoreCase(host) && !"127.0.0.1".equals(host) && !"[::1]".equals(
                host
            )) {
                throw new IllegalArgumentException("Set spring.datasource.url to a loopback host.");
            }
            final String path = uri.getPath();
            if (path == null || path.length() < 2) {
                throw new IllegalArgumentException(
                    "Include a database name in spring.datasource.url."
                );
            }

            final int port = uri.getPort();
            recreateDatabase(
                username.isBlank() ? null : username,
                host,
                port == -1 ? 5432 : port,
                path.substring(1)
            );

            // Run migration files.
            flyway.migrate();
        };
    }

    /**
     * Creates a runner that seeds the test database after Flyway migrations and Hibernate
     * initialization have completed.
     *
     * <p>
     * Every registered {@link DatabaseSeeder} must be annotated with {@link Priority}. The runner
     * checks all seeders before inserting any data and fails if an annotation is missing. Seeders
     * run sequentially in ascending priority order (lower values run first). Seeders with the same
     * priority run in alphabetical order of their fully qualified class names.
     *
     * <p>
     * The {@code generateEntities()} method of each seeder receives the same base seed from
     * {@code test.seeder.seed}, which defaults to 471 when the property is absent.
     *
     * <p>
     * For each seeder, the runner calls {@code generateAndSeed()} with the count from
     * {@code test.seeder.count}, which defaults to 100 when the property is absent.
     *
     * @param seed    the base seed passed to each database seeder for repeatable data generation
     * @param count   the number of entities requested from each database seeder
     * @param seeders the database seeders supplied by Spring
     * @return an application runner that invokes each seeder during startup
     * @throws IllegalStateException if a {@link DatabaseSeeder} subclass lacks {@link Priority}
     * @author James Chen, Codex
     */
    @Bean
    private ApplicationRunner seedTestDatabase(
        @Value("${test.seeder.seed:471}") final long seed,
        @Value("${test.seeder.count:100}") final int count,
        final List<DatabaseSeeder<?>> seeders
    ) {
        return args -> {
            for (final DatabaseSeeder<?> seeder : seeders) {
                final Class<?> seederClass = seeder.getClass();
                if (seederClass.getAnnotation(Priority.class) == null) {
                    throw new IllegalStateException(
                        String.format(
                            "Database seeder %s is not annotated by %s",
                            seederClass.getName(),
                            Priority.class.getName()
                        )
                    );
                }
            }

            final List<DatabaseSeeder<?>> orderedSeeders = seeders.stream().sorted(
                Comparator.comparingInt(
                    seeder -> seeder.getClass().getAnnotation(Priority.class).value()
                ).thenComparing(seeder -> seeder.getClass().getName())
            ).toList();
            for (final DatabaseSeeder<?> seeder : orderedSeeders) {
                seeder.generateAndSeed(seed, count);
            }
        };
    }

    /**
     * Recreates the database.
     *
     * <p>
     * This method connects to the {@code postgres} database and executes the following two SQL
     * statements:
     *
     * {@snippet lang = sql :
     *     DROP DATABASE IF EXISTS "db_name" WITH (FORCE);
     *     CREATE DATABASE "db_name";
     * }
     *
     * Here, {@code db_name} represents the given database name. This operation permanently deletes
     * all records in the database. Therefore, this method should only be called in a test
     * environment.
     *
     * <p>
     * The test database will be dropped forcibly. If it does not exist, the DROP statement is a
     * no-op.
     *
     * <p>
     * The maintenance connection uses the same loopback host and port as the test database. The
     * driver quotes the database name as a SQL identifier and looks up the password in
     * {@code .pgpass}. The entry must match {@code postgres} or use a wildcard for the database
     * name.
     *
     * @param username     the PostgreSQL username, or {@code null} to use the driver's default
     * @param host         the loopback host hosting the test database
     * @param port         the port on which the PostgreSQL server is listening
     * @param databaseName the name of the database
     * @throws IllegalStateException if connecting to PostgreSQL or recreating the database fails
     * @author James Chen, Codex
     */
    private static void recreateDatabase(
        final String username,
        final String host,
        final int port,
        final String databaseName
    ) {
        try (Connection connection = DriverManager.getConnection(
            String.format("%s%s:%d/postgres", POSTGRES_JDBC_PREFIX, host, port),
            username,
            null
        ); Statement statement = connection.createStatement()) {
            final String identifier = statement.enquoteIdentifier(databaseName, true);
            connection.setAutoCommit(true);
            statement.executeUpdate("DROP DATABASE IF EXISTS " + identifier + " WITH (FORCE)");
            LOGGER.info("Dropped database {}", databaseName);
            statement.executeUpdate("CREATE DATABASE " + identifier);
            LOGGER.info("Created database {}", databaseName);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not recreate the test database.", exception);
        }
    }
}
