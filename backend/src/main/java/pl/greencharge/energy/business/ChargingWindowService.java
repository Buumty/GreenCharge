package pl.greencharge.energy.business;

import org.springframework.stereotype.Service;
import pl.greencharge.energy.business.exception.InvalidChargingDurationException;
import pl.greencharge.energy.dto.ChargingWindow;
import pl.greencharge.energy.integration.CarbonIntensityClient;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.Optional;
import java.util.TreeMap;

import static pl.greencharge.energy.business.GenerationIntervalValidator.LONDON;

@Service
public class ChargingWindowService {

    private final CarbonIntensityClient client;
    private final Clock clock;

    public ChargingWindowService(CarbonIntensityClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    public Optional<ChargingWindow> findBestWindow(int hours) {
        if (hours < 1 || hours > 6) {
            throw new InvalidChargingDurationException();
        }

        LocalDate tomorrow = LocalDate.ofInstant(clock.instant(), LONDON).plusDays(1);
        Instant start = tomorrow.atStartOfDay(LONDON).toInstant();
        Instant end = tomorrow.plusDays(2).atStartOfDay(LONDON).toInstant();

        var intervalsByStart = new TreeMap<Instant, GenerationInterval>();

        for (GenerationInterval interval : client.getGeneration(start, end)) {
            if (GenerationIntervalValidator.isValid(interval, start, end)) {
                intervalsByStart.putIfAbsent(interval.from(), interval);
            }
        }

        return selectBestWindow(intervalsByStart.values(), hours);
    }

    private static Optional<ChargingWindow> selectBestWindow(Collection<GenerationInterval> intervals, int hours) {
        int requiredIntervals = hours * 2;

        Deque<BigDecimal> window = new ArrayDeque<>(requiredIntervals);

        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal bestSum = null;
        Instant previousEnd = null;
        Instant bestEnd = null;

        for (GenerationInterval interval : intervals) {
            if (!interval.from().equals(previousEnd)) {
                window.clear();
                sum = BigDecimal.ZERO;
            }
            if (window.size() == requiredIntervals) {
                sum = sum.subtract(window.removeFirst());
            }

            BigDecimal percentage = CleanEnergy.percentage(interval);
            window.addLast(percentage);
            sum = sum.add(percentage);
            previousEnd = interval.to();

            if (window.size() == requiredIntervals && (bestSum == null || sum.compareTo(bestSum) > 0)) {
                bestSum = sum;
                bestEnd = interval.to();
            }
        }

        if (bestSum == null) {
            return Optional.empty();
        }

        BigDecimal average = bestSum.divide(BigDecimal.valueOf(requiredIntervals), 2, RoundingMode.HALF_UP);
        return Optional.of(new ChargingWindow(bestEnd.minus(Duration.ofHours(hours)), bestEnd, hours, average));
    }
}
