package pl.greencharge.energy.business;

import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class GenerationIntervalValidator {

    static final ZoneId LONDON = ZoneId.of("Europe/London");
    static final Duration INTERVAL_DURATION = Duration.ofMinutes(30);
    private static final BigDecimal MAX_PERCENTAGE = BigDecimal.valueOf(100);

    private GenerationIntervalValidator() {
    }

    public static boolean isValid(GenerationInterval interval, Instant start, Instant end) {
        return interval != null
                && interval.from() != null
                && interval.to() != null
                && !interval.from().isBefore(start)
                && !interval.to().isAfter(end)
                && Duration.between(interval.from(), interval.to()).equals(INTERVAL_DURATION)
                && interval.from().atZone(LONDON).toLocalTime().toNanoOfDay() % INTERVAL_DURATION.toNanos() == 0
                && hasValidGenerationMix(interval.generationMix());
    }

    private static boolean hasValidGenerationMix(List<FuelShare> generationMix) {
        if (generationMix == null || generationMix.isEmpty()) {
            return false;
        }

        Set<String> fuels = new HashSet<>();
        for (FuelShare share : generationMix) {
            if (share == null || share.fuel() == null || share.fuel().isBlank()
                    || share.percentage() == null
                    || share.percentage().compareTo(BigDecimal.ZERO) < 0
                    || share.percentage().compareTo(MAX_PERCENTAGE) > 0
                    || !fuels.add(share.fuel())) {
                return false;
            }
        }
        return true;
    }
}
