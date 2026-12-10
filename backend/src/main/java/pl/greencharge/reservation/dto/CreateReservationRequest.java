package pl.greencharge.reservation.dto;

import java.time.Instant;

public record CreateReservationRequest(Long chargerId, Instant startAt, Integer durationHours) {
}
