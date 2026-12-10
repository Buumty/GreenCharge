package pl.greencharge.energy.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ChargingWindow(Instant from, Instant to, int durationHours, BigDecimal cleanEnergyPercentage) {
}
