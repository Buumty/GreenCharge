package pl.greencharge.energy.business;

import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.util.Set;

public final class CleanEnergy {

    private static final Set<String> SOURCES = Set.of("biomass", "nuclear", "hydro", "wind", "solar");

    private CleanEnergy() {
    }

    public static BigDecimal percentage(GenerationInterval interval) {
        return interval.generationMix().stream()
                .filter(share -> SOURCES.contains(share.fuel()))
                .map(FuelShare::percentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
