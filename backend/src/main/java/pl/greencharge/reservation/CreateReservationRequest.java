package pl.greencharge.reservation;

import java.time.Instant;

public record CreateReservationRequest(Long chargerId, Instant startAt, Integer durationHours) {
}
