package pl.greencharge.reservation.business;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class ReservationService {

    private static final Instant SUPPORTED_TIMESTAMP_MIN = Instant.EPOCH;
    private static final Instant SUPPORTED_TIMESTAMP_LIMIT = Instant.parse("+294277-01-01T00:00:00Z");

    private final ChargerRepository chargerRepository;
    private final ReservationRepository reservationRepository;
    private final Clock clock;

    public ReservationService(ChargerRepository chargerRepository, ReservationRepository reservationRepository,
                              Clock clock) {
        this.chargerRepository = chargerRepository;
        this.reservationRepository = reservationRepository;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationResponse createReservation(UUID userId, CreateReservationRequest request) {
        validateUserId(userId);
        validateRequest(request);
        Long chargerId = request.chargerId();
        Charger charger = chargerRepository.findByIdForUpdate(chargerId)
                .orElseThrow(() -> new ChargerNotFoundException(chargerId));

        Instant now = clock.instant();
        Instant startAt = request.startAt();
        if (startAt.isBefore(now)) {
            throw new InvalidInputException("startAt must not be in the past.");
        }

        Instant endAt = startAt.plus(Duration.ofHours(request.durationHours()));
        validateTimestamp(endAt, "endAt");
        if (reservationRepository.existsOverlappingReservation(chargerId, startAt, endAt)) {
            throw new ReservationConflictException();
        }

        Reservation reservation = new Reservation(charger, userId, startAt, endAt, now);
        return toResponse(reservationRepository.save(reservation));
    }

    @Transactional(readOnly = true)
    public List<ReservationResponse> getMyReservations(UUID userId) {
        validateUserId(userId);
        return reservationRepository.findByUserIdOrderByStartAtAscIdAsc(userId).stream()
                .map(ReservationService::toResponse)
                .toList();
    }

    @Transactional
    public void cancelReservation(UUID userId, Long reservationId) {
        validateUserId(userId);
        validatePositiveId(reservationId, "reservationId");
        Reservation reservation = reservationRepository.findByIdAndUserId(reservationId, userId)
                .orElseThrow(ReservationNotFoundException::new);
        reservationRepository.delete(reservation);
    }

    @Transactional(readOnly = true)
    public List<OccupiedSlot> getChargerAvailability(Long chargerId, Instant rangeStart, Instant rangeEnd) {
        validatePositiveId(chargerId, "chargerId");
        validateTimestamp(rangeStart, "rangeStart");
        validateTimestamp(rangeEnd, "rangeEnd");
        if (!rangeStart.isBefore(rangeEnd)) {
            throw new InvalidInputException("rangeStart must be before rangeEnd.");
        }
        if (!chargerRepository.existsById(chargerId)) {
            throw new ChargerNotFoundException(chargerId);
        }

        return reservationRepository.findOverlappingByChargerId(chargerId, rangeStart, rangeEnd).stream()
                .map(reservation -> new OccupiedSlot(reservation.getStartAt(), reservation.getEndAt()))
                .toList();
    }

    private static void validateRequest(CreateReservationRequest request) {
        if (request == null) {
            throw new InvalidInputException("Reservation request is required.");
        }
        validatePositiveId(request.chargerId(), "chargerId");
        validateTimestamp(request.startAt(), "startAt");
        Integer hours = request.durationHours();
        if (hours == null || hours < 1 || hours > 6) {
            throw new InvalidInputException("durationHours must be between 1 and 6.");
        }
    }

    private static void validateTimestamp(Instant timestamp, String field) {
        if (timestamp == null) {
            throw new InvalidInputException(field + " is required.");
        }
        if (timestamp.isBefore(SUPPORTED_TIMESTAMP_MIN) || !timestamp.isBefore(SUPPORTED_TIMESTAMP_LIMIT)) {
            throw new InvalidInputException(field + " is outside the supported timestamp range.");
        }
        if (!timestamp.equals(timestamp.truncatedTo(ChronoUnit.MICROS))) {
            throw new InvalidInputException(field + " must have at most microsecond precision.");
        }
    }

    private static void validateUserId(UUID userId) {
        if (userId == null) {
            throw new InvalidInputException("userId is required.");
        }
    }

    private static void validatePositiveId(Long id, String field) {
        if (id == null || id <= 0) {
            throw new InvalidInputException(field + " must be a positive ID.");
        }
    }

    private static ReservationResponse toResponse(Reservation reservation) {
        Instant startAt = reservation.getStartAt();
        Instant endAt = reservation.getEndAt();
        int hours = Math.toIntExact(Duration.between(startAt, endAt).toHours());
        return new ReservationResponse(reservation.getId(), reservation.getCharger().getId(), startAt, endAt, hours);
    }
}
