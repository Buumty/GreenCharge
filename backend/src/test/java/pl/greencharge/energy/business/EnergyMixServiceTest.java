package pl.greencharge.energy.business;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pl.greencharge.energy.dto.DailyEnergyMix;
import pl.greencharge.energy.integration.CarbonIntensityClient;
import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class EnergyMixServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-14T23:15:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.parse("2026-07-15");
    private static final LocalDate TOMORROW = TODAY.plusDays(1);
    private static final LocalDate DAY_AFTER_TOMORROW = TODAY.plusDays(2);
    private static final Instant START = Instant.parse("2026-07-14T23:00:00Z");
    private static final Instant END = Instant.parse("2026-07-17T23:00:00Z");
    private static final FuelShare WIND = share("wind", "100");

    private final CarbonIntensityClient client = mock(CarbonIntensityClient.class);
    private final EnergyMixService service = new EnergyMixService(client, CLOCK);

    @Test
    void requestsThreeLondonDaysOnceAndReturnsThemInOrder() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(END.minusSeconds(1800), WIND),
                interval(START, WIND),
                interval(START.plusSeconds(24 * 3600), share("gas", "75"))));

        List<DailyEnergyMix> result = service.getEnergyMix();

        verify(client).getGeneration(START, END);
        verifyNoMoreInteractions(client);
        assertThat(result).extracting(DailyEnergyMix::date).containsExactly(TODAY, TOMORROW, DAY_AFTER_TOMORROW);
        assertThat(result).extracting(DailyEnergyMix::availableIntervals).containsExactly(1, 1, 1);
        assertThat(result).extracting(DailyEnergyMix::expectedIntervals).containsExactly(48, 48, 48);
        assertThat(result).extracting(DailyEnergyMix::cleanEnergyPercentage)
                .containsExactly(new BigDecimal("100.00"), new BigDecimal("0.00"), new BigDecimal("100.00"));
    }

    @Test
    void averagesAvailableIntervalsAndRoundsOnlyFinalPercentages() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, share("wind", "45.003"), share("nuclear", "20.004"), share("gas", "34.994")),
                interval(START.plusSeconds(3600), share("wind", "45.005"), share("nuclear", "20.004"),
                        share("gas", "34.996"))));

        assertThat(service.getEnergyMix()).containsExactly(
                new DailyEnergyMix(TODAY, Map.of(
                        "wind", new BigDecimal("45.00"),
                        "nuclear", new BigDecimal("20.00"),
                        "gas", new BigDecimal("35.00")), new BigDecimal("65.01"), 2, 48),
                emptyDay(TOMORROW),
                emptyDay(DAY_AFTER_TOMORROW));
    }

    @Test
    void returnsAnEmptyResultForACompletelyMissingDayBetweenAvailableDays() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, WIND), interval(END.minusSeconds(1800), WIND)));

        List<DailyEnergyMix> result = service.getEnergyMix();

        assertThat(result.get(1)).isEqualTo(emptyDay(TOMORROW));
        assertThat(result).extracting(DailyEnergyMix::availableIntervals).containsExactly(1, 0, 1);
    }

    @Test
    void returnsThreeEmptyDaysWhenApiReturnsNoIntervals() {
        when(client.getGeneration(START, END)).thenReturn(List.of());

        assertThat(service.getEnergyMix()).containsExactly(
                emptyDay(TODAY), emptyDay(TOMORROW), emptyDay(DAY_AFTER_TOMORROW));
    }

    @Test
    void excludesOutOfRangeWrongLengthMisalignedAndEmptyIntervals() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START.minusSeconds(1800), WIND),
                interval(END, WIND),
                new GenerationInterval(START, START.plusSeconds(900), List.of(WIND)),
                interval(START.plusSeconds(900), WIND),
                interval(START.plusNanos(1), WIND),
                interval(START.plusSeconds(1800)),
                new GenerationInterval(START.plusSeconds(3600), START.plusSeconds(5400), null),
                new GenerationInterval(null, START.plusSeconds(1800), List.of(WIND))));

        assertThat(service.getEnergyMix()).containsExactly(
                emptyDay(TODAY), emptyDay(TOMORROW), emptyDay(DAY_AFTER_TOMORROW));
    }

    @Test
    void countsOnlyTheFirstValidIntervalWithTheSameStart() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START),
                interval(START, WIND),
                interval(START, share("gas", "100")),
                interval(START.plusSeconds(1800), share("wind", "50"))));

        assertThat(service.getEnergyMix().getFirst()).isEqualTo(new DailyEnergyMix(
                TODAY, Map.of("wind", new BigDecimal("75.00")), new BigDecimal("75.00"), 2, 48));
    }

    @Test
    void skipsWholeInvalidIntervalAndStillAggregatesValidIntervals() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, share("wind", "80")),
                interval(START.plusSeconds(1800), WIND, new FuelShare("gas", null)),
                interval(START.plusSeconds(3600), share("wind", "40"))));

        assertThat(service.getEnergyMix().getFirst()).isEqualTo(new DailyEnergyMix(
                TODAY, Map.of("wind", new BigDecimal("60.00")), new BigDecimal("60.00"), 2, 48));
    }

    @Test
    void averagesSourcesOverAllValidIntervalsWhenSomeSourcesAreAbsent() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, share("wind", "60"), share("gas", "40")),
                interval(START.plusSeconds(1800), share("gas", "100"))));

        assertThat(service.getEnergyMix().getFirst()).isEqualTo(new DailyEnergyMix(
                TODAY, Map.of("wind", new BigDecimal("30.00"), "gas", new BigDecimal("70.00")),
                new BigDecimal("30.00"), 2, 48));
    }

    @Test
    void preservesUnknownSourceNameAndExcludesItFromCleanEnergy() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, share("Wind", "100"))));

        assertThat(service.getEnergyMix().getFirst()).isEqualTo(new DailyEnergyMix(
                TODAY, Map.of("Wind", new BigDecimal("100.00")), new BigDecimal("0.00"), 1, 48));
    }

    @Test
    void keepsPercentagesWhenTotalExceedsOneHundred() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, share("wind", "70"), share("gas", "45"))));

        assertThat(service.getEnergyMix().getFirst()).isEqualTo(new DailyEnergyMix(
                TODAY, Map.of("wind", new BigDecimal("70.00"), "gas", new BigDecimal("45.00")),
                new BigDecimal("70.00"), 1, 48));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-03-29, 2026-03-29T00:00:00Z, 2026-03-29T23:00:00Z, 2026-03-31T23:00:00Z, 46",
            "2026-10-25, 2026-10-24T23:00:00Z, 2026-10-26T00:00:00Z, 2026-10-28T00:00:00Z, 50"
    })
    void usesActualDayLengthAndAcceptsAllDistinctIntervals(
            LocalDate date, Instant start, Instant nextDay, Instant end, int count) {
        var dstService = new EnergyMixService(client, Clock.fixed(start.plusSeconds(3600), ZoneOffset.UTC));
        List<GenerationInterval> intervals = IntStream.range(0, count)
                .mapToObj(index -> interval(start.plusSeconds(1800L * index), WIND))
                .toList();
        when(client.getGeneration(start, end)).thenReturn(intervals);

        List<DailyEnergyMix> result = dstService.getEnergyMix();

        verify(client).getGeneration(start, end);
        assertThat(intervals.getLast().to()).isEqualTo(nextDay);
        assertThat(result).containsExactly(
                new DailyEnergyMix(date, Map.of("wind", new BigDecimal("100.00")),
                        new BigDecimal("100.00"), count, count),
                emptyDay(date.plusDays(1)),
                emptyDay(date.plusDays(2)));
    }

    private static DailyEnergyMix emptyDay(LocalDate date) {
        return new DailyEnergyMix(date, Map.of(), null, 0, 48);
    }

    private static GenerationInterval interval(Instant from, FuelShare... shares) {
        return new GenerationInterval(from, from.plusSeconds(1800), List.of(shares));
    }

    private static FuelShare share(String fuel, String percentage) {
        return new FuelShare(fuel, new BigDecimal(percentage));
    }
}
