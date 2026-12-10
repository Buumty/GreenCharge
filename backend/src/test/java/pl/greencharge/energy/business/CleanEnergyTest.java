package pl.greencharge.energy.business;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CleanEnergyTest {

    @ParameterizedTest
    @ValueSource(strings = {"biomass", "nuclear", "hydro", "wind", "solar"})
    void includesCleanSourceAndExcludesFossilGas(String cleanSource) {
        var interval = new GenerationInterval(Instant.EPOCH, Instant.EPOCH.plusSeconds(1800), List.of(
                new FuelShare(cleanSource, new BigDecimal("37.125")),
                new FuelShare("gas", new BigDecimal("62.875"))));

        assertThat(CleanEnergy.percentage(interval)).isEqualByComparingTo("37.125");
    }
}
