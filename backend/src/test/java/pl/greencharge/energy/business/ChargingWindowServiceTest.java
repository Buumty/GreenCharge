package pl.greencharge.energy.business;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import pl.greencharge.energy.business.exception.InvalidChargingDurationException;
import pl.greencharge.energy.dto.ChargingWindow;
import pl.greencharge.energy.integration.CarbonIntensityClient;
import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ChargingWindowServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-14T23:15:00Z"), ZoneOffset.UTC);
    private static final Instant START = Instant.parse("2026-07-15T23:00:00Z");
    private static final Instant END = Instant.parse("2026-07-17T23:00:00Z");

    private final CarbonIntensityClient client = mock(CarbonIntensityClient.class);
    private final ChargingWindowService service = new ChargingWindowService(client, CLOCK);

    @Test
    void requestsTwoLondonDaysOnceAndFindsBestOneHourWindowStartingOnHalfHour() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, "10"), interval(START.plusSeconds(1800), "70"),
                interval(START.plusSeconds(3600), "90.01"), interval(START.plusSeconds(5400), "30")));

        assertThat(service.findBestWindow(1)).contains(window(START.plusSeconds(1800), 1, "80.01"));
        verify(client).getGeneration(START, END);
        verifyNoMoreInteractions(client);
    }

    @Test
    void acceptsSixHoursAndFindsWindowOfTwelveIntervals() {
        List<GenerationInterval> intervals = IntStream.range(0, 12)
                .mapToObj(index -> interval(START.plusSeconds(index * 1800L), "75"))
                .toList();
        when(client.getGeneration(START, END)).thenReturn(intervals);

        assertThat(service.findBestWindow(6)).contains(window(START, 6, "75.00"));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 7})
    void rejectsUnsupportedDurationBeforeCallingClient(int hours) {
        assertThatExceptionOfType(InvalidChargingDurationException.class)
                .isThrownBy(() -> service.findBestWindow(hours))
                .withMessage("Charging duration must be between 1 and 6 hours.");
        verifyNoInteractions(client);
    }

    @Test
    void sortsIntervalsAndKeepsFirstValidDuplicateInApiOrder() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START.plusSeconds(1800), "40"),
                interval(START, "101"),
                interval(START, "20"),
                interval(START, "100")));

        assertThat(service.findBestWindow(1)).contains(window(START, 1, "30.00"));
    }

    @Test
    void excludesIntervalsOutsideBothRangeBoundaries() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START.minusSeconds(1800), "100"), interval(START, "70"),
                interval(END.minusSeconds(1800), "70"), interval(END, "100")));

        assertThat(service.findBestWindow(1)).isEmpty();
    }

    @Test
    void findsWindowAcrossLocalMidnight() {
        Instant midnight = Instant.parse("2026-07-16T23:00:00Z");
        Instant from = midnight.minusSeconds(1800);
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(from, "75"), interval(midnight, "80")));

        assertThat(service.findBestWindow(1)).contains(window(from, 1, "77.50"));
    }

    @Test
    void doesNotJoinIntervalsSeparatedByGap() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, "90"), interval(START.plusSeconds(3600), "100")));

        assertThat(service.findBestWindow(1)).isEmpty();
    }

    @Test
    void resetsSumAtGapAndFindsBetterWindowAfterIt() {
        Instant afterGap = START.plusSeconds(5400);
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, "100"), interval(START.plusSeconds(1800), "0"),
                interval(afterGap, "90"), interval(afterGap.plusSeconds(1800), "40"),
                interval(afterGap.plusSeconds(3600), "70")));

        assertThat(service.findBestWindow(1)).contains(window(afterGap, 1, "65.00"));
    }

    @Test
    void keepsEarliestWindowWhenExactSumsAreEqual() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START.plusSeconds(3600), "60.0"),
                interval(START.plusSeconds(1800), "80.000"),
                interval(START, "60.00")));

        assertThat(service.findBestWindow(1)).contains(window(START, 1, "70.00"));
    }

    @Test
    void comparesExactSumsWhenRoundedAveragesWouldTie() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, "50.001"), interval(START.plusSeconds(1800), "50.000"),
                interval(START.plusSeconds(3600), "50.003")));

        assertThat(service.findBestWindow(1)).contains(window(START.plusSeconds(1800), 1, "50.00"));
    }

    @Test
    void acceptsWindowWithNoCleanEnergy() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, "0"), interval(START.plusSeconds(1800), "0")));

        assertThat(service.findBestWindow(1)).contains(window(START, 1, "0.00"));
    }

    @Test
    void returnsEmptyWhenApiProvidesNoData() {
        when(client.getGeneration(START, END)).thenReturn(List.of());

        assertThat(service.findBestWindow(1)).isEmpty();
    }

    @Test
    void returnsEmptyWhenTooFewIntervalsAreAvailable() {
        when(client.getGeneration(START, END)).thenReturn(List.of(
                interval(START, "80"), interval(START.plusSeconds(1800), "90"),
                interval(START.plusSeconds(3600), "100")));

        assertThat(service.findBestWindow(2)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "2026-03-28T12:00:00Z, 2026-03-29T00:00:00Z, 2026-03-30T23:00:00Z, 2026-03-29T00:30:00Z",
            "2026-10-24T12:00:00Z, 2026-10-24T23:00:00Z, 2026-10-27T00:00:00Z, 2026-10-25T00:30:00Z"
    })
    void usesLocalDateBoundariesAndRealElapsedTimeAtClockChanges(
            Instant now, Instant rangeStart, Instant rangeEnd, Instant windowStart) {
        var dstService = new ChargingWindowService(client, Clock.fixed(now, ZoneOffset.UTC));
        when(client.getGeneration(rangeStart, rangeEnd)).thenReturn(List.of(
                interval(windowStart, "70"), interval(windowStart.plusSeconds(1800), "90")));

        assertThat(dstService.findBestWindow(1)).contains(window(windowStart, 1, "80.00"));
        verify(client).getGeneration(rangeStart, rangeEnd);
    }

    private static GenerationInterval interval(Instant from, String cleanPercentage) {
        return new GenerationInterval(from, from.plusSeconds(1800),
                List.of(new FuelShare("wind", new BigDecimal(cleanPercentage))));
    }

    private static ChargingWindow window(Instant from, int hours, String cleanPercentage) {
        return new ChargingWindow(from, from.plus(Duration.ofHours(hours)), hours, new BigDecimal(cleanPercentage));
    }
}
