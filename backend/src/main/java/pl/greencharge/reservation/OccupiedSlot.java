package pl.greencharge.reservation;

import java.time.Instant;

public record OccupiedSlot(Instant startAt, Instant endAt) {
}
