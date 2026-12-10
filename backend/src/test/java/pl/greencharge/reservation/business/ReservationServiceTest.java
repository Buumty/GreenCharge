package pl.greencharge.reservation.business;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import pl.greencharge.charger.business.exception.ChargerNotFoundException;
import pl.greencharge.charger.persistence.Charger;
import pl.greencharge.charger.persistence.ChargerRepository;
import pl.greencharge.reservation.business.exception.InvalidInputException;
import pl.greencharge.reservation.business.exception.ReservationConflictException;
import pl.greencharge.reservation.business.exception.ReservationNotFoundException;
import pl.greencharge.reservation.dto.CreateReservationRequest;
import pl.greencharge.reservation.dto.OccupiedSlot;
import pl.greencharge.reservation.dto.ReservationResponse;
import pl.greencharge.reservation.persistence.Reservation;
import pl.greencharge.reservation.persistence.ReservationRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ReservationServiceTest {

    private static final UUID USER_ID = UUID.fromString("123e4567-e89b-42d3-a456-426614174000");
    private static final UUID OTHER_USER_ID = UUID.fromString("123e4567-e89b-42d3-a456-426614174001");
    private static final Long CHARGER_ID = 2L;
    private static final Long RESERVATION_ID = 17L;
    private static final Instant NOW = Instant.parse("2026-12-08T10:15:12.123456Z");
    private static final Instant START = Instant.parse("2026-12-12T23:13:45.123456Z");
    private static final Instant END = Instant.parse("2026-12-13T01:13:45.123456Z");
    private static final CreateReservationRequest REQUEST = new CreateReservationRequest(CHARGER_ID, START, 2);

    private final ChargerRepository chargerRepository = mock(ChargerRepository.class);
    private final ReservationRepository reservationRepository = mock(ReservationRepository.class);
    private final Charger charger = mock(Charger.class);
    private final ReservationService service = new ReservationService(
            chargerRepository, reservationRepository, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void locksReadsClockChecksConflictAndSavesInOrder() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenReturn(NOW);
        allowCreation();
        var orderedService = new ReservationService(chargerRepository, reservationRepository, clock);

        assertThat(orderedService.createReservation(USER_ID, REQUEST))
                .isEqualTo(new ReservationResponse(RESERVATION_ID, CHARGER_ID, START, END, 2));

        InOrder calls = inOrder(chargerRepository, clock, reservationRepository);
        var saved = ArgumentCaptor.forClass(Reservation.class);
        calls.verify(chargerRepository).findByIdForUpdate(CHARGER_ID);
        calls.verify(clock).instant();
        calls.verify(reservationRepository).existsOverlappingReservation(CHARGER_ID, START, END);
        calls.verify(reservationRepository).save(saved.capture());
        verifyNoMoreInteractions(chargerRepository, clock, reservationRepository);
        assertThat(saved.getValue()).usingRecursiveComparison()
                .isEqualTo(new Reservation(charger, USER_ID, START, END, NOW));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-12T23:13:45.123456Z, 1, 2026-12-13T00:13:45.123456Z",
            "2026-12-12T23:13:45.123456Z, 6, 2026-12-13T05:13:45.123456Z",
            "2027-03-28T00:45:00Z, 1, 2027-03-28T01:45:00Z",
            "2027-10-31T00:45:00Z, 1, 2027-10-31T01:45:00Z"
    })
    void usesElapsedHoursAcrossMidnightAndLondonClockChanges(Instant start, int hours, Instant end) {
        allowCreation();

        var request = new CreateReservationRequest(CHARGER_ID, start, hours);

        assertThat(service.createReservation(USER_ID, request))
                .isEqualTo(new ReservationResponse(RESERVATION_ID, CHARGER_ID, start, end, hours));
    }

    @ParameterizedTest
    @MethodSource("invalidCreations")
    void rejectsInvalidCreationBeforeUsingRepositories(UUID userId, CreateReservationRequest request) {
        assertThatIllegalArgumentException().isThrownBy(() -> service.createReservation(userId, request));
        verifyNoInteractions(chargerRepository, reservationRepository);
    }

    private static Stream<Arguments> invalidCreations() {
        return Stream.of(
                arguments(null, REQUEST),
                arguments(USER_ID, null),
                arguments(USER_ID, new CreateReservationRequest(null, START, 2)),
                arguments(USER_ID, new CreateReservationRequest(0L, START, 2)),
                arguments(USER_ID, new CreateReservationRequest(-1L, START, 2)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, null, 2)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, START, null)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, START, -1)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, START, 0)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, START, 7)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, START.plusNanos(1), 2)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, Instant.MIN, 1)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, Instant.MAX, 1)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID, Instant.EPOCH.minusNanos(1_000), 1)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID,
                        Instant.parse("-4713-11-24T00:00:00Z"), 1)),
                arguments(USER_ID, new CreateReservationRequest(CHARGER_ID,
                        Instant.parse("+294277-01-01T00:00:00Z"), 1)));
    }

    @Test
    void rejectsMissingChargerWithoutCheckingForConflicts() {
        when(chargerRepository.findByIdForUpdate(CHARGER_ID)).thenReturn(Optional.empty());

        assertThatExceptionOfType(ChargerNotFoundException.class)
                .isThrownBy(() -> service.createReservation(USER_ID, REQUEST));
        verifyNoInteractions(reservationRepository);
    }

    @Test
    void rejectsPastStartAfterTakingLock() {
        when(chargerRepository.findByIdForUpdate(CHARGER_ID)).thenReturn(Optional.of(charger));
        var request = new CreateReservationRequest(CHARGER_ID, NOW.minusNanos(1_000), 1);

        assertThatIllegalArgumentException().isThrownBy(() -> service.createReservation(USER_ID, request))
                .withMessageContaining("past");
        verify(chargerRepository).findByIdForUpdate(CHARGER_ID);
        verifyNoInteractions(reservationRepository);
    }

    @Test
    void acceptsStartEqualToCurrentInstant() {
        allowCreation();
        var request = new CreateReservationRequest(CHARGER_ID, NOW, 1);

        assertThat(service.createReservation(USER_ID, request))
                .isEqualTo(new ReservationResponse(RESERVATION_ID, CHARGER_ID, NOW, NOW.plusSeconds(3600), 1));
    }

    @Test
    void rejectsStartThatBecamePastWhileWaitingForLock() {
        Instant proposedStart = NOW.plusSeconds(5);
        var currentTime = new AtomicReference<>(NOW);
        Clock advancingClock = mock(Clock.class);
        when(advancingClock.instant()).thenAnswer(invocation -> currentTime.get());
        when(chargerRepository.findByIdForUpdate(CHARGER_ID)).thenAnswer(invocation -> {
            currentTime.set(proposedStart.plusNanos(1));
            return Optional.of(charger);
        });
        var waitingService = new ReservationService(chargerRepository, reservationRepository, advancingClock);
        var request = new CreateReservationRequest(CHARGER_ID, proposedStart, 1);

        assertThatIllegalArgumentException().isThrownBy(() -> waitingService.createReservation(USER_ID, request))
                .withMessageContaining("past");
        verifyNoInteractions(reservationRepository);
    }

    @Test
    void rejectsConflictWithoutSaving() {
        when(chargerRepository.findByIdForUpdate(CHARGER_ID)).thenReturn(Optional.of(charger));
        when(reservationRepository.existsOverlappingReservation(CHARGER_ID, START, END))
                .thenReturn(true);

        assertThatExceptionOfType(ReservationConflictException.class)
                .isThrownBy(() -> service.createReservation(USER_ID, REQUEST));
        verify(reservationRepository).existsOverlappingReservation(CHARGER_ID, START, END);
        verifyNoMoreInteractions(reservationRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"+294276-12-31T23:00:00Z", "+294276-12-31T23:00:00.000001Z"})
    void rejectsEndAtOrBeyondSupportedLimitBeforeCheckingForConflicts(Instant startAt) {
        when(chargerRepository.findByIdForUpdate(CHARGER_ID)).thenReturn(Optional.of(charger));
        var request = new CreateReservationRequest(CHARGER_ID, startAt, 1);

        assertThatExceptionOfType(InvalidInputException.class)
                .isThrownBy(() -> service.createReservation(USER_ID, request))
                .withMessage("endAt is outside the supported timestamp range.");
        verifyNoInteractions(reservationRepository);
    }

    @Test
    void mapsUsersPastAndFutureReservationsInRepositoryOrder() {
        when(charger.getId()).thenReturn(CHARGER_ID);
        Instant past = NOW.minus(Duration.ofHours(3));
        List<Reservation> reservations = List.of(
                storedReservation(1L, USER_ID, past, NOW),
                storedReservation(2L, USER_ID, START, END),
                storedReservation(3L, USER_ID, START, START.plusSeconds(3600)));
        when(reservationRepository.findByUserIdOrderByStartAtAscIdAsc(USER_ID)).thenReturn(reservations);

        assertThat(service.getMyReservations(USER_ID)).containsExactly(
                new ReservationResponse(1L, CHARGER_ID, past, NOW, 3),
                new ReservationResponse(2L, CHARGER_ID, START, END, 2),
                new ReservationResponse(3L, CHARGER_ID, START, START.plusSeconds(3600), 1));
        verify(reservationRepository).findByUserIdOrderByStartAtAscIdAsc(USER_ID);
        verifyNoMoreInteractions(reservationRepository);
    }

    @Test
    void returnsEmptyListWhenUserHasNoReservations() {
        when(reservationRepository.findByUserIdOrderByStartAtAscIdAsc(USER_ID)).thenReturn(List.of());

        assertThat(service.getMyReservations(USER_ID)).isEmpty();
    }

    @Test
    void rejectsMissingUserForOwnReservations() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.getMyReservations(null));
        verifyNoInteractions(chargerRepository, reservationRepository);
    }

    @Test
    void deletesOwnedReservationEvenIfItIsInThePast() {
        Reservation reservation = storedReservation(
                RESERVATION_ID, USER_ID, NOW.minus(Duration.ofHours(2)), NOW.minus(Duration.ofHours(1)));
        when(reservationRepository.findByIdAndUserId(RESERVATION_ID, USER_ID)).thenReturn(Optional.of(reservation));

        service.cancelReservation(USER_ID, RESERVATION_ID);

        verify(reservationRepository).findByIdAndUserId(RESERVATION_ID, USER_ID);
        verify(reservationRepository).delete(reservation);
        verifyNoMoreInteractions(reservationRepository);
        verifyNoInteractions(chargerRepository);
    }

    @Test
    void reportsMissingReservationWithoutDeleting() {
        when(reservationRepository.findByIdAndUserId(RESERVATION_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatExceptionOfType(ReservationNotFoundException.class)
                .isThrownBy(() -> service.cancelReservation(USER_ID, RESERVATION_ID))
                .withMessage("Reservation not found.");
        verify(reservationRepository).findByIdAndUserId(RESERVATION_ID, USER_ID);
        verifyNoMoreInteractions(reservationRepository);
    }

    @Test
    void treatsAnotherUsersReservationAsMissingWithoutDeleting() {
        Reservation otherReservation = storedReservation(RESERVATION_ID, OTHER_USER_ID, START, END);
        when(reservationRepository.findByIdAndUserId(RESERVATION_ID, OTHER_USER_ID))
                .thenReturn(Optional.of(otherReservation));

        assertThatExceptionOfType(ReservationNotFoundException.class)
                .isThrownBy(() -> service.cancelReservation(USER_ID, RESERVATION_ID))
                .withMessage("Reservation not found.");
        verify(reservationRepository).findByIdAndUserId(RESERVATION_ID, USER_ID);
        verifyNoMoreInteractions(reservationRepository);
    }

    @ParameterizedTest
    @MethodSource("invalidCancellations")
    void rejectsInvalidCancellationBeforeUsingRepositories(UUID userId, Long reservationId) {
        assertThatIllegalArgumentException().isThrownBy(() -> service.cancelReservation(userId, reservationId));
        verifyNoInteractions(chargerRepository, reservationRepository);
    }

    private static Stream<Arguments> invalidCancellations() {
        return Stream.of(arguments(null, RESERVATION_ID), arguments(USER_ID, null),
                arguments(USER_ID, 0L), arguments(USER_ID, -1L));
    }

    @Test
    void returnsOccupiedSlotsInRepositoryOrderWithoutClippingBoundaries() {
        Instant firstStart = START.minusSeconds(1800);
        Instant secondEnd = END.plusSeconds(1800);
        Reservation first = storedReservation(1L, USER_ID, firstStart, START.plusSeconds(1800));
        Reservation second = storedReservation(2L, OTHER_USER_ID, END.minusSeconds(1800), secondEnd);
        when(chargerRepository.existsById(CHARGER_ID)).thenReturn(true);
        when(reservationRepository.findOverlappingByChargerId(CHARGER_ID, START, END))
                .thenReturn(List.of(first, second));

        assertThat(service.getChargerAvailability(CHARGER_ID, START, END)).containsExactly(
                new OccupiedSlot(firstStart, START.plusSeconds(1800)),
                new OccupiedSlot(END.minusSeconds(1800), secondEnd));
        InOrder calls = inOrder(chargerRepository, reservationRepository);
        calls.verify(chargerRepository).existsById(CHARGER_ID);
        calls.verify(reservationRepository).findOverlappingByChargerId(CHARGER_ID, START, END);
    }

    @Test
    void returnsEmptyListWhenChargerHasNoOccupiedSlots() {
        when(chargerRepository.existsById(CHARGER_ID)).thenReturn(true);
        when(reservationRepository.findOverlappingByChargerId(CHARGER_ID, START, END)).thenReturn(List.of());

        assertThat(service.getChargerAvailability(CHARGER_ID, START, END)).isEmpty();
    }

    @Test
    void rejectsAvailabilityForMissingChargerWithoutQueryingReservations() {
        when(chargerRepository.existsById(CHARGER_ID)).thenReturn(false);

        assertThatExceptionOfType(ChargerNotFoundException.class)
                .isThrownBy(() -> service.getChargerAvailability(CHARGER_ID, START, END));
        verifyNoInteractions(reservationRepository);
    }

    @ParameterizedTest
    @MethodSource("invalidAvailabilityRequests")
    void rejectsInvalidAvailabilityBeforeUsingRepositories(Long chargerId, Instant start, Instant end) {
        assertThatIllegalArgumentException().isThrownBy(() -> service.getChargerAvailability(chargerId, start, end));
        verifyNoInteractions(chargerRepository, reservationRepository);
    }

    private static Stream<Arguments> invalidAvailabilityRequests() {
        return Stream.of(arguments(null, START, END), arguments(0L, START, END), arguments(-1L, START, END),
                arguments(CHARGER_ID, null, END), arguments(CHARGER_ID, START, null),
                arguments(CHARGER_ID, END, START), arguments(CHARGER_ID, START, START),
                arguments(CHARGER_ID, START.plusNanos(1), END),
                arguments(CHARGER_ID, START, END.plusNanos(1)),
                arguments(CHARGER_ID, Instant.EPOCH.minusNanos(1_000), END),
                arguments(CHARGER_ID, Instant.parse("-4713-11-24T00:00:00Z"), END),
                arguments(CHARGER_ID, START, Instant.parse("+294277-01-01T00:00:00Z")),
                arguments(CHARGER_ID, Instant.MIN, END), arguments(CHARGER_ID, START, Instant.MAX));
    }

    @Test
    void acceptsSupportedCalendarBoundsAtMicrosecondPrecision() {
        Instant first = Instant.EPOCH;
        Instant last = Instant.parse("+294276-12-31T23:59:59.999999Z");
        when(chargerRepository.existsById(CHARGER_ID)).thenReturn(true);
        when(reservationRepository.findOverlappingByChargerId(CHARGER_ID, first, last)).thenReturn(List.of());

        assertThat(service.getChargerAvailability(CHARGER_ID, first, last)).isEmpty();
        verify(reservationRepository).findOverlappingByChargerId(CHARGER_ID, first, last);
    }

    private void allowCreation() {
        when(chargerRepository.findByIdForUpdate(CHARGER_ID)).thenReturn(Optional.of(charger));
        when(charger.getId()).thenReturn(CHARGER_ID);
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(invocation -> {
            Reservation saved = spy(invocation.getArgument(0, Reservation.class));
            doReturn(RESERVATION_ID).when(saved).getId();
            return saved;
        });
    }

    private Reservation storedReservation(Long id, UUID userId, Instant startAt, Instant endAt) {
        Reservation reservation = spy(new Reservation(charger, userId, startAt, endAt, NOW));
        doReturn(id).when(reservation).getId();
        return reservation;
    }
}
