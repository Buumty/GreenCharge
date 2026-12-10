package pl.greencharge.reservation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pl.greencharge.reservation.business.ReservationService;
import pl.greencharge.reservation.business.exception.InvalidInputException;
import pl.greencharge.reservation.business.exception.ReservationConflictException;
import pl.greencharge.reservation.business.exception.ReservationNotFoundException;
import pl.greencharge.reservation.dto.CreateReservationRequest;
import pl.greencharge.reservation.dto.OccupiedSlot;
import pl.greencharge.reservation.dto.ReservationResponse;
import pl.greencharge.reservation.persistence.Reservation;
import pl.greencharge.reservation.persistence.ReservationRepository;
import pl.greencharge.support.PostgresIntegrationTest;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ReservationIntegrationTest extends PostgresIntegrationTest {

    private static final UUID OWNER = UUID.fromString("123e4567-e89b-42d3-a456-426614174000");
    private static final UUID OTHER = UUID.fromString("123e4567-e89b-42d3-a456-426614174001");
    private static final Instant START = Instant.parse("2026-03-28T23:15:45.123456Z");
    private static final Instant SUPPORTED_MIN = Instant.EPOCH;
    private static final Instant SUPPORTED_MAX = Instant.parse("+294276-12-31T23:59:59.999999Z");

    @Autowired
    private ReservationService service;

    @Autowired
    private ReservationRepository repository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void commitsAndRoundTripsGeneratedIdOwnerChargerAndMicrosecondTimestamps() {
        ReservationResponse result = create(OWNER, CHARGER_ONE, START, 2);

        assertThat(result.id()).isPositive();
        assertThat(result).isEqualTo(new ReservationResponse(result.id(), CHARGER_ONE, START, plusHours(START, 2), 2));
        assertStored(result, OWNER);
        assertThat(repository.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-03-28T23:30:00Z, 1, 2026-03-29T00:30:00Z",
            "2026-03-29T00:30:00Z, 1, 2026-03-29T01:30:00Z",
            "2026-10-25T00:30:00Z, 1, 2026-10-25T01:30:00Z"
    })
    void persistsElapsedTimeAcrossMidnightAndBothLondonClockChanges(Instant start, int hours, Instant end) {
        ReservationResponse result = create(OWNER, CHARGER_ONE, start, hours);

        assertThat(result.endAt()).isEqualTo(end);
        assertStored(result, OWNER);
    }

    @ParameterizedTest
    @CsvSource({"0,4", "-1,2", "3,2", "1,2", "-1,6"})
    void rejectsOverlapsAndKeepsOnlyCommittedOriginal(int offsetHours, int duration) {
        ReservationResponse original = create(OWNER, CHARGER_ONE, START, 4);

        assertThatExceptionOfType(ReservationConflictException.class)
                .isThrownBy(() -> create(OTHER, CHARGER_ONE, plusHours(START, offsetHours), duration));

        assertThat(repository.count()).isEqualTo(1);
        assertStored(original, OWNER);
        assertThat(service.getMyReservations(OTHER)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"1,-1", "1,4", "1,5", "2,0"})
    void acceptsTouchingDisjointOrDifferentChargerReservations(long chargerId, int offsetHours) {
        ReservationResponse original = create(OWNER, CHARGER_ONE, START, 4);

        ReservationResponse added = create(OTHER, chargerId, plusHours(START, offsetHours), 1);

        assertThat(repository.count()).isEqualTo(2);
        assertStored(original, OWNER);
        assertStored(added, OTHER);
    }

    @Test
    void enforcesOwnershipOrdersTiesByIdAndReusesFreedSlot() {
        ReservationResponse later = create(OWNER, CHARGER_ONE, plusHours(START, 6), 1);
        ReservationResponse earlier = create(OWNER, CHARGER_ONE, START, 1);
        ReservationResponse sameStart = create(OWNER, CHARGER_TWO, START, 1);
        ReservationResponse other = create(OTHER, CHARGER_ONE, plusHours(START, 3), 1);

        assertThat(service.getMyReservations(OWNER)).containsExactly(earlier, sameStart, later);
        assertThat(service.getMyReservations(OTHER)).containsExactly(other);
        assertThatExceptionOfType(ReservationNotFoundException.class)
                .isThrownBy(() -> service.cancelReservation(OWNER, other.id()));
        assertStored(other, OTHER);

        service.cancelReservation(OWNER, earlier.id());

        assertThat(repository.existsById(earlier.id())).isFalse();
        assertThat(service.getMyReservations(OWNER)).containsExactly(sameStart, later);
        ReservationResponse replacement = create(OTHER, CHARGER_ONE, earlier.startAt(), earlier.durationHours());
        assertThat(replacement.startAt()).isEqualTo(earlier.startAt());
        assertThat(replacement.endAt()).isEqualTo(earlier.endAt());
        assertThat(service.getMyReservations(OTHER)).containsExactly(replacement, other);
        assertThat(repository.count()).isEqualTo(4);
    }

    @Test
    void calendarReturnsFullOverlappingSlotsInOrderForRequestedCharger() {
        ReservationResponse right = create(OWNER, CHARGER_ONE, plusHours(START, 7), 2);
        ReservationResponse inside = create(OTHER, CHARGER_ONE, plusHours(START, 2), 1);
        ReservationResponse left = create(OWNER, CHARGER_ONE, plusHours(START, -1), 2);
        create(OTHER, CHARGER_TWO, START, 2);

        assertThat(service.getChargerAvailability(CHARGER_ONE, START, plusHours(START, 8)))
                .containsExactly(slot(left), slot(inside), slot(right));
    }

    @Test
    void calendarIncludesEnclosingReservationAndExcludesTouchingSlots() {
        create(OWNER, CHARGER_ONE, plusHours(START, -1), 1);
        ReservationResponse enclosing = create(OWNER, CHARGER_ONE, START, 4);
        create(OTHER, CHARGER_ONE, plusHours(START, 4), 1);

        assertThat(service.getChargerAvailability(CHARGER_ONE, plusHours(START, 1), plusHours(START, 3)))
                .containsExactly(slot(enclosing));
        assertThat(service.getChargerAvailability(CHARGER_ONE, START, plusHours(START, 4)))
                .containsExactly(slot(enclosing));
    }

    @Test
    void bindsSupportedBoundsInCalendarQuery() {
        ReservationResponse ordinary = create(OWNER, CHARGER_ONE, START, 1);

        assertThat(service.getChargerAvailability(CHARGER_ONE, SUPPORTED_MIN, SUPPORTED_MAX))
                .containsExactly(slot(ordinary));
    }

    @Test
    void readsReservationAtSupportedCalendarMinimum() {
        Instant end = plusHours(SUPPORTED_MIN, 1);
        jdbc.update("""
                insert into reservations (charger_id, user_id, start_at, end_at, created_at)
                values (?, ?, ?, ?, ?)
                """, CHARGER_ONE, OWNER, SUPPORTED_MIN.atOffset(ZoneOffset.UTC),
                end.atOffset(ZoneOffset.UTC), NOW.atOffset(ZoneOffset.UTC));

        assertThat(service.getChargerAvailability(CHARGER_ONE, SUPPORTED_MIN, end))
                .containsExactly(new OccupiedSlot(SUPPORTED_MIN, end));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-4713-11-24T00:00:00Z", "1969-12-31T23:59:59.999999Z"})
    void rejectsCalendarStartBeforeSupportedMinimum(Instant rangeStart) {
        assertThatExceptionOfType(InvalidInputException.class)
                .isThrownBy(() -> service.getChargerAvailability(CHARGER_ONE, rangeStart, START))
                .withMessage("rangeStart is outside the supported timestamp range.");
    }

    @Test
    void roundTripsAReservationEndingAtMaximumSupportedTimestamp() {
        Instant start = plusHours(SUPPORTED_MAX, -1);
        ReservationResponse result = create(OWNER, CHARGER_ONE, start, 1);

        assertThat(result.endAt()).isEqualTo(SUPPORTED_MAX);
        assertStored(result, OWNER);
        assertThat(service.getChargerAvailability(CHARGER_ONE, start, SUPPORTED_MAX)).containsExactly(slot(result));
    }

    private ReservationResponse create(UUID owner, long chargerId, Instant start, int hours) {
        return service.createReservation(owner, new CreateReservationRequest(chargerId, start, hours));
    }

    private void assertStored(ReservationResponse response, UUID owner) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setReadOnly(true);
        transaction.executeWithoutResult(status -> {
            Reservation stored = repository.findById(response.id()).orElseThrow();
            assertThat(stored.getUserId()).isEqualTo(owner);
            assertThat(stored.getCharger().getId()).isEqualTo(response.chargerId());
            assertThat(stored.getStartAt()).isEqualTo(response.startAt());
            assertThat(stored.getEndAt()).isEqualTo(response.endAt());
            assertThat(stored.getCreatedAt()).isEqualTo(NOW);
        });
    }

    private static Instant plusHours(Instant instant, int hours) {
        return instant.plus(Duration.ofHours(hours));
    }

    private static OccupiedSlot slot(ReservationResponse reservation) {
        return new OccupiedSlot(reservation.startAt(), reservation.endAt());
    }
}
