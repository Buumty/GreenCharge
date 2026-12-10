



package pl.greencharge.energy.business;

import org.springframework.stereotype.Service;
import pl.greencharge.energy.dto.DailyEnergyMix;
import pl.greencharge.energy.integration.CarbonIntensityClient;
import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static pl.greencharge.energy.business.GenerationIntervalValidator.INTERVAL_DURATION;
import static pl.greencharge.energy.business.GenerationIntervalValidator.LONDON;

@Service
public class EnergyMixService {

    private static final int FORECAST_DAYS = 3;

    private final CarbonIntensityClient client;
    private final Clock clock;

    public EnergyMixService(CarbonIntensityClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    public List<DailyEnergyMix> getEnergyMix() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), LONDON);
        LocalDate endDate = today.plusDays(FORECAST_DAYS);
        Instant start = startOfDay(today);
        Instant end = startOfDay(endDate);
        Map<LocalDate, List<GenerationInterval>> intervalsByDate = new HashMap<>();
        Set<Instant> seenStarts = new HashSet<>();

        for (GenerationInterval interval : client.getGeneration(start, end)) {
            if (GenerationIntervalValidator.isValid(interval, start, end) && seenStarts.add(interval.from())) {
                LocalDate date = LocalDate.ofInstant(interval.from(), LONDON);
                intervalsByDate.computeIfAbsent(date, ignored -> new ArrayList<>()).add(interval);
            }
        }

        return today.datesUntil(endDate)
                .map(date -> summarize(date, intervalsByDate.getOrDefault(date, List.of())))
                .toList();
    }

    private static DailyEnergyMix summarize(LocalDate date, List<GenerationInterval> intervals) {
        int expectedIntervals = Math.toIntExact(
                Duration.between(startOfDay(date), startOfDay(date.plusDays(1))).dividedBy(INTERVAL_DURATION));
        if (intervals.isEmpty()) {
            return new DailyEnergyMix(date, Map.of(), null, 0, expectedIntervals);
        }

        Map<String, BigDecimal> totals = new HashMap<>();
        BigDecimal cleanTotal = BigDecimal.ZERO;
        for (GenerationInterval interval : intervals) {
            for (FuelShare share : interval.generationMix()) {
                totals.merge(share.fuel(), share.percentage(), BigDecimal::add);
            }
            cleanTotal = cleanTotal.add(CleanEnergy.percentage(interval));
        }

        BigDecimal count = BigDecimal.valueOf(intervals.size());
        totals.replaceAll((fuel, total) -> total.divide(count, 2, RoundingMode.HALF_UP));
        BigDecimal cleanAverage = cleanTotal.divide(count, 2, RoundingMode.HALF_UP);
        return new DailyEnergyMix(date, Map.copyOf(totals), cleanAverage, intervals.size(), expectedIntervals);
    }

    private static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(LONDON).toInstant();
    }
}
