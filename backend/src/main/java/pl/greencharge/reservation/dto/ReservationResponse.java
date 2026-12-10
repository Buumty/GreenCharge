package pl.greencharge.reservation.dto;

import java.time.Instant;

public record ReservationResponse(Long id, Long chargerId, Instant startAt, Instant endAt, int durationHours) {
}
