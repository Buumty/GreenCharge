package pl.greencharge.reservation.dto;

import java.time.Instant;

public record OccupiedSlot(Instant startAt, Instant endAt) {
}
