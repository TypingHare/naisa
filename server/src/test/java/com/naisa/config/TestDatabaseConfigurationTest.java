package com.naisa.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import jakarta.annotation.Priority;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import com.naisa.test.seed.ClientDatabaseSeeder;
import com.naisa.test.seed.DatabaseSeeder;
import com.naisa.test.seed.SportDatabaseSeeder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies the test-profile startup runner without starting PostgreSQL.
 *
 * @author Vincent Lai, Codex, Andrew Hsu, Codex
 */
class TestDatabaseConfigurationTest {
    private final ClientDatabaseSeeder clients = mock(ClientDatabaseSeeder.class);
    private final SportDatabaseSeeder sports = mock(SportDatabaseSeeder.class);
    private final SamePrioritySeeder tied = mock(SamePrioritySeeder.class);
    private final DataSourceProperties database = new DataSourceProperties();
    private final ApplicationContextRunner context = new ApplicationContextRunner(() -> {
        final AnnotationConfigApplicationContext application =
            new AnnotationConfigApplicationContext();
        application.setEnvironment(new MockEnvironment());
        return application;
    }).withPropertyValues("spring.profiles.active=test").withUserConfiguration(
        TestDatabaseConfiguration.class
    ).withBean(DataSourceProperties.class, () -> database).withBean(
        SportDatabaseSeeder.class,
        () -> sports
    ).withBean(ClientDatabaseSeeder.class, () -> clients).withBean(
        SamePrioritySeeder.class,
        () -> tied
    );

    @Test
    void defaultProfileDoesNotRegisterTestDatabaseStartupHooks() {
        context.withPropertyValues("spring.profiles.active=").run(
            beans -> assertThat(beans).doesNotHaveBean(FlywayMigrationStrategy.class)
                .doesNotHaveBean(ApplicationRunner.class)
        );
    }

    @ParameterizedTest
    @CsvSource({ "localhost, '', 5432,", "127.0.0.1, ':5544', 5544, architect",
            "[::1], ':5544', 5544, architect" })
    void recreatesTheConfiguredDatabaseBeforeMigrating(
        final String host,
        final String urlPort,
        final int port,
        final String username
    ) {
        database.setUrl("jdbc:postgresql://" + host + urlPort + "/venue_test");
        final String maintenanceUrl = "jdbc:postgresql://" + host + ":" + port + "/postgres";
        final Connection connection = mock(Connection.class);
        final Statement statement = mock(Statement.class);
        final Flyway flyway = mock(Flyway.class);
        context.withPropertyValues(
            "spring.datasource.username=" + (username == null ? "" : username)
        ).run(beans -> {
            try (MockedStatic<DriverManager> driver = mockStatic(DriverManager.class)) {
                driver.when(() -> DriverManager.getConnection(maintenanceUrl, username, null))
                    .thenReturn(connection);
                when(connection.createStatement()).thenReturn(statement);
                when(statement.enquoteIdentifier("venue_test", true)).thenReturn("\"venue_test\"");
                beans.getBean(FlywayMigrationStrategy.class).migrate(flyway);
                final InOrder order = inOrder(connection, statement, flyway);
                order.verify(statement).enquoteIdentifier("venue_test", true);
                order.verify(connection).setAutoCommit(true);
                order.verify(statement).executeUpdate(
                    "DROP DATABASE IF EXISTS \"venue_test\" WITH (FORCE)"
                );
                order.verify(statement).executeUpdate("CREATE DATABASE \"venue_test\"");
                order.verify(flyway).migrate();
            }
        });
    }

    @Test
    void skipsMigrationWhenDatabaseRecreationFails() {
        database.setUrl("jdbc:postgresql://localhost/venue_test");
        final Flyway flyway = mock(Flyway.class);
        final SQLException failure = new SQLException("connection failed");
        context.run(beans -> {
            try (MockedStatic<DriverManager> driver = mockStatic(DriverManager.class)) {
                driver.when(
                    () -> DriverManager.getConnection(
                        "jdbc:postgresql://localhost:5432/postgres",
                        null,
                        null
                    )
                ).thenThrow(failure);
                assertThatThrownBy(
                    () -> beans.getBean(FlywayMigrationStrategy.class).migrate(flyway)
                ).isInstanceOf(IllegalStateException.class).hasCause(failure);
                verifyNoInteractions(flyway);
            }
        });
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
        strings = { "jdbc:postgresql:venue_test", "jdbc:postgresql://localhost",
                "jdbc:postgresql://localhost/", "jdbc:postgresql://db.example.invalid/venue_test" })
    void rejectsInvalidTestDatabaseUrlBeforeConnecting(final String url) {
        database.setUrl(url);
        final Flyway flyway = mock(Flyway.class);

        context.run(beans -> {
            try (MockedStatic<DriverManager> driver = mockStatic(DriverManager.class)) {
                assertThatThrownBy(
                    () -> beans.getBean(FlywayMigrationStrategy.class).migrate(flyway)
                ).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(
                    "spring.datasource.url"
                );
                driver.verifyNoInteractions();
                verifyNoInteractions(flyway);
            }
        });
    }

    @ParameterizedTest
    @CsvSource({ "false, 471, 100", "true, 93, 0" })
    void seedsInPriorityThenClassNameOrder(
        final boolean override,
        final long seed,
        final int count
    ) {
        final ApplicationContextRunner configured = override ? context.withPropertyValues(
            "test.seeder.seed=" + seed,
            "test.seeder.count=" + count
        ) : context;
        configured.run(beans -> {
            beans.getBean(ApplicationRunner.class).run(null);
            final InOrder order = inOrder(tied, clients, sports);
            order.verify(tied).generateAndSeed(seed, count);
            order.verify(clients).generateAndSeed(seed, count);
            order.verify(sports).generateAndSeed(seed, count);
            order.verifyNoMoreInteractions();
        });
    }

    @Test
    void rejectsAnUnprioritizedSeederBeforeAnyWrites() {
        final DatabaseSeeder<?> unprioritized = mock(DatabaseSeeder.class);
        context.withBean(DatabaseSeeder.class, () -> unprioritized).run(beans -> {
            final ApplicationRunner runner = beans.getBean(ApplicationRunner.class);
            assertThatThrownBy(() -> runner.run(null)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Priority");
            verifyNoInteractions(tied, clients, sports, unprioritized);
        });
    }

    // This class sorts ahead of ClientDatabaseSeeder by fully qualified name at the same priority.
    @Priority(100)
    static final class SamePrioritySeeder extends DatabaseSeeder<Object> {
        @Override
        public List<Object> generateEntities(final long seed, final int count) {
            return List.of();
        }

        @Override
        public void seed(final List<Object> entities) {
        }
    }
}
