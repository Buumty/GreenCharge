package pl.greencharge.reservation;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import pl.greencharge.reservation.persistence.Reservation;
import pl.greencharge.support.PostgresIntegrationTest;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReservationConstraintsTest extends PostgresIntegrationTest {

    private static final UUID OWNER = UUID.fromString("123e4567-e89b-42d3-a456-426614174000");
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-03-28T23:30:00Z");
    private static final String INSERT = """
            insert into reservations (charger_id, user_id, start_at, end_at, created_at)
            values (?, ?, ?, ?, ?) returning id
            """;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void appliesAllMigrationsAndStartsHibernateInValidateMode() {
        assertThat(jdbc.queryForList("""
                select version || ':' || script from flyway_schema_history
                where success order by installed_rank
                """, String.class)).containsExactly(
                "1:V1__create_chargers.sql", "2:V2__create_reservations.sql", "3:V3__seed_chargers.sql");
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history", Long.class)).isEqualTo(3L);
        assertThat(jdbc.queryForList("select id || ':' || name from chargers order by id", String.class))
                .containsExactly("1:Charger 1", "2:Charger 2", "3:Charger 3");
        assertThat(entityManagerFactory.getProperties()).containsEntry("hibernate.hbm2ddl.auto", "validate");
        assertThat(entityManagerFactory.getMetamodel().entity(Reservation.class)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 6})
    void acceptsWholeHourDurationBounds(int hours) {
        Long id = insert(CHARGER_ONE, START.plusHours(hours));

        assertThat(id).isPositive();
        Instant storedEnd = jdbc.queryForObject("select end_at from reservations where id = ?",
                (rs, row) -> rs.getObject(1, OffsetDateTime.class).toInstant(), id);
        assertThat(storedEnd).isEqualTo(START.plusHours(hours).toInstant());
    }

    @Test
    void rejectsUnknownChargerWithForeignKeyViolation() {
        assertViolation(() -> insert(Long.MAX_VALUE, START.plusHours(1)), "23503",
                error -> assertThat(error.getServerErrorMessage().getConstraint())
                        .isEqualTo("fk_reservations_charger"));
    }

    @ParameterizedTest
    @CsvSource({"0,id", "1,charger_id", "2,user_id", "3,start_at", "4,end_at", "5,created_at"})
    void rejectsNullInRequiredColumn(int index, String column) {
        Object[] values = {100L, CHARGER_ONE, OWNER, START, START.plusHours(1), NOW.atOffset(ZoneOffset.UTC)};
        values[index] = null;
        assertViolation(() -> jdbc.update("""
                insert into reservations (id, charger_id, user_id, start_at, end_at, created_at)
                values (?, ?, ?, ?, ?, ?)
                """, values), "23502", error -> assertThat(error.getServerErrorMessage().getColumn()).isEqualTo(column));
    }

    @ParameterizedTest
    @ValueSource(ints = {-60, 0})
    void rejectsEndAtOrBeforeStart(int minutes) {
        assertViolation(() -> insert(CHARGER_ONE, START.plusMinutes(minutes)), "23514",
                error -> assertThat(error.getServerErrorMessage().getConstraint())
                        .isIn("chk_reservations_end_after_start", "chk_reservations_duration_range"));
    }

    @ParameterizedTest
    @CsvSource({"30,chk_reservations_duration_range", "420,chk_reservations_duration_range",
            "90,chk_reservations_duration_whole_hours"})
    void rejectsInvalidDurationsInDatabase(int minutes, String constraint) {
        assertViolation(() -> insert(CHARGER_ONE, START.plusMinutes(minutes)), "23514",
                error -> assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo(constraint));
    }

    private Long insert(long chargerId, OffsetDateTime end) {
        return jdbc.queryForObject(INSERT, Long.class, chargerId, OWNER, START, end, NOW.atOffset(ZoneOffset.UTC));
    }

    private void assertViolation(Runnable operation, String sqlState, Consumer<PSQLException> details) {
        assertThatThrownBy(operation::run).isInstanceOf(DataIntegrityViolationException.class)
                .hasRootCauseInstanceOf(PSQLException.class)
                .rootCause().isInstanceOfSatisfying(PSQLException.class, error -> {
                    assertThat(error.getSQLState()).isEqualTo(sqlState);
                    details.accept(error);
                });
        assertThat(jdbc.queryForObject("select count(*) from reservations", Long.class)).isZero();
    }
}
