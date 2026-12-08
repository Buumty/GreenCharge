package pl.greencharge.reservation;

import java.time.Instant;

public record ReservationResponse(Long id, Long chargerId, Instant startAt, Instant endAt, int durationHours) {
}
