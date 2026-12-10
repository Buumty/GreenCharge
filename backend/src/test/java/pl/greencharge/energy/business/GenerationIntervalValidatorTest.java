package pl.greencharge.energy.business;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationIntervalValidatorTest {

    private static final Instant START = Instant.parse("2026-07-14T23:00:00Z");
    private static final Instant END = START.plusSeconds(3600);
    private static final Instant MIDPOINT = START.plusSeconds(1800);
    private static final FuelShare WIND = new FuelShare("wind", new BigDecimal("40"));

    @Test
    void acceptsAlignedIntervalsThatTouchTheRangeBoundaries() {
        assertThat(GenerationIntervalValidator.isValid(intervalAt(START), START, END)).isTrue();
        assertThat(GenerationIntervalValidator.isValid(intervalAt(MIDPOINT), START, END)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("invalidIntervals")
    void rejectsIntervalsWithInvalidTimeOrMissingMix(GenerationInterval interval) {
        assertThat(GenerationIntervalValidator.isValid(interval, START, END)).isFalse();
    }

    private static Stream<GenerationInterval> invalidIntervals() {
        return Stream.of(
                null,
                new GenerationInterval(null, MIDPOINT, List.of(WIND)),
                new GenerationInterval(START, null, List.of(WIND)),
                intervalAt(START.minusSeconds(1800)),
                intervalAt(END),
                new GenerationInterval(START, START.plusSeconds(900), List.of(WIND)),
                new GenerationInterval(START, END, List.of(WIND)),
                intervalAt(START.plusSeconds(900)),
                intervalAt(START.plusSeconds(1)),
                intervalAt(START.plusNanos(1)),
                new GenerationInterval(START, MIDPOINT, null),
                new GenerationInterval(START, MIDPOINT, List.of()));
    }

    @ParameterizedTest
    @MethodSource("invalidShares")
    void rejectsWholeIntervalWhenAnyShareIsInvalid(FuelShare invalidShare) {
        var interval = new GenerationInterval(START, MIDPOINT, Arrays.asList(WIND, invalidShare));

        assertThat(GenerationIntervalValidator.isValid(interval, START, END)).isFalse();
    }

    private static Stream<FuelShare> invalidShares() {
        return Stream.of(
                null,
                new FuelShare(null, BigDecimal.ONE),
                new FuelShare("", BigDecimal.ONE),
                new FuelShare(" \t", BigDecimal.ONE),
                new FuelShare("gas", null),
                new FuelShare("gas", new BigDecimal("-0.001")),
                new FuelShare("gas", new BigDecimal("100.001")),
                new FuelShare("wind", BigDecimal.ONE));
    }

    @Test
    void acceptsPercentageBoundsAndUnknownSourceEvenWhenTotalExceedsOneHundred() {
        var interval = new GenerationInterval(START, MIDPOINT, List.of(
                WIND, new FuelShare("wave", new BigDecimal("100.000")),
                new FuelShare("solar", new BigDecimal("0.000"))));

        assertThat(GenerationIntervalValidator.isValid(interval, START, END)).isTrue();
    }

    private static GenerationInterval intervalAt(Instant start) {
        return new GenerationInterval(start, start.plusSeconds(1800), List.of(WIND));
    }
}
