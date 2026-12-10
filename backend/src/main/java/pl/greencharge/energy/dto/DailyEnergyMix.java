package pl.greencharge.energy.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

public record DailyEnergyMix(
        LocalDate date,
        Map<String, BigDecimal> generationMix,
        BigDecimal cleanEnergyPercentage,
        int availableIntervals,
        int expectedIntervals
) {
}
