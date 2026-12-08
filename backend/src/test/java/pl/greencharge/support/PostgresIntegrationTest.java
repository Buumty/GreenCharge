package pl.greencharge.support;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayConnectionDetails;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.location=classpath:/integration-test.yml",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:1/test-container-required",
        "spring.flyway.url=jdbc:postgresql://127.0.0.1:1/test-container-required"
})
@Import(PostgresIntegrationTest.Configuration.class)
@ResourceLock("greencharge-postgres")
public abstract class PostgresIntegrationTest {

    protected static final Instant NOW = Instant.parse("2026-03-20T12:00:00.123456Z");
    protected static final long CHARGER_ONE = 1L;
    protected static final long CHARGER_TWO = 2L;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Flyway flyway;

    @Autowired
    private PostgreSQLContainer postgres;

    @BeforeEach
    void clearReservationsFromTestContainer() throws SQLException {
        assertThat(postgres.isRunning()).isTrue();
        try (Connection applicationConnection = dataSource.getConnection();
             Connection migrationConnection = flyway.getConfiguration().getDataSource().getConnection()) {
            assertTestConnection(applicationConnection);
            assertTestConnection(migrationConnection);
            assertThat(applicationConnection.getAutoCommit()).isTrue();
            try (var statement = applicationConnection.createStatement()) {
                statement.executeUpdate("DELETE FROM public.reservations");
            }
        }
    }

    private void assertTestConnection(Connection connection) throws SQLException {
        assertThat(connection.getMetaData().getURL()).isEqualTo(postgres.getJdbcUrl());
        assertThat(connection.getCatalog()).isEqualTo(postgres.getDatabaseName());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Configuration {

        @Bean
        @ServiceConnection(type = {JdbcConnectionDetails.class, FlywayConnectionDetails.class})
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:18.7")
                    .withDatabaseName("greencharge_test")
                    .withCommand("postgres", "-c", "statement_timeout=15000", "-c", "lock_timeout=10000");
        }

        @Bean
        @Primary
        Clock integrationClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
