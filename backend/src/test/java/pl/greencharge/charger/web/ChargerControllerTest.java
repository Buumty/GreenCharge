package pl.greencharge.charger.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import pl.greencharge.charger.business.ChargerService;
import pl.greencharge.charger.business.exception.ChargerNotFoundException;
import pl.greencharge.charger.dto.ChargerResponse;
import pl.greencharge.charger.persistence.ChargerRepository;
import pl.greencharge.reservation.business.ReservationService;
import pl.greencharge.reservation.dto.OccupiedSlot;
import pl.greencharge.reservation.persistence.ReservationRepository;
import pl.greencharge.reservation.web.ReservationExceptionHandler;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.json.JsonCompareMode.STRICT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChargerControllerTest {

    private static final String PATH = "/api/chargers";
    private static final Instant START = Instant.parse("2026-12-09T12:00:00Z");
    private static final Instant END = Instant.parse("2026-12-09T13:00:00Z");

    private final ChargerService chargerService = mock(ChargerService.class);
    private final ReservationService reservationService = mock(ReservationService.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new ChargerController(chargerService, reservationService))
            .setControllerAdvice(new ReservationExceptionHandler())
            .build();

    @Test
    void returnsOnlyChargerDtosInServiceOrder() throws Exception {
        when(chargerService.getChargers()).thenReturn(
                List.of(new ChargerResponse(2L, "Charger 2"), new ChargerResponse(1L, "Charger 1")));

        mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id":2,"name":"Charger 2"},{"id":1,"name":"Charger 1"}]
                        """, STRICT));
        verify(chargerService).getChargers();
        verifyNoInteractions(reservationService);
    }

    @Test
    void returnsEmptyChargerList() throws Exception {
        when(chargerService.getChargers()).thenReturn(List.of());

        mvc.perform(get(PATH)).andExpect(status().isOk()).andExpect(content().json("[]", STRICT));
    }

    @Test
    void returnsFullOccupiedSlotsWithoutInternalIdentifiersOrCaching() throws Exception {
        when(reservationService.getChargerAvailability(1L, START, END)).thenReturn(
                List.of(new OccupiedSlot(START.minusSeconds(1800), END.plusSeconds(1800))));

        mvc.perform(get(PATH + "/1/reservations").param("rangeStart", START.toString())
                        .param("rangeEnd", END.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().json("""
                        [{"startAt":"2026-12-09T11:30:00Z","endAt":"2026-12-09T13:30:00Z"}]
                        """, STRICT));
        verify(reservationService).getChargerAvailability(1L, START, END);
        verifyNoInteractions(chargerService);
    }

    @Test
    void returnsEmptyAvailabilityWithoutCaching() throws Exception {
        when(reservationService.getChargerAvailability(1L, START, END)).thenReturn(List.of());

        mvc.perform(get(PATH + "/1/reservations").param("rangeStart", START.toString())
                        .param("rangeEnd", END.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().json("[]", STRICT));
    }

    @ParameterizedTest
    @CsvSource({
            "bad-id, 2026-12-09T12:00:00Z, 2026-12-09T13:00:00Z",
            "1, invalid, 2026-12-09T13:00:00Z",
            "1, 2026-12-09T12:00:00Z, invalid"
    })
    void rejectsMalformedPathOrRangeBeforeDelegation(String id, String start, String end) throws Exception {
        mvc.perform(get(PATH + "/{id}/reservations", id).param("rangeStart", start).param("rangeEnd", end))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Invalid or missing request parameter."));
        verifyNoInteractions(reservationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rangeStart", "rangeEnd"})
    void rejectsMissingRangeParameter(String supplied) throws Exception {
        mvc.perform(get(PATH + "/1/reservations").param(supplied, START.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid or missing request parameter."));
        verifyNoInteractions(reservationService);
    }

    @Test
    void mapsRejectedReversedRangeToBadRequest() throws Exception {
        ChargerRepository chargerRepository = mock(ChargerRepository.class);
        ReservationRepository reservations = mock(ReservationRepository.class);
        var validator = new ReservationService(
                chargerRepository, reservations, Clock.fixed(START, ZoneOffset.UTC));
        when(reservationService.getChargerAvailability(1L, END, START))
                .thenAnswer(call -> validator.getChargerAvailability(1L, END, START));

        mvc.perform(get(PATH + "/1/reservations").param("rangeStart", END.toString())
                        .param("rangeEnd", START.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("rangeStart must be before rangeEnd."));
        verifyNoInteractions(chargerRepository, reservations);
    }

    @Test
    void rejectsUnsupportedHistoricalRangeWithProblemDetail() throws Exception {
        Instant historical = Instant.parse("-4713-11-24T00:00:00Z");
        ChargerRepository chargerRepository = mock(ChargerRepository.class);
        ReservationRepository reservations = mock(ReservationRepository.class);
        var validator = new ReservationService(
                chargerRepository, reservations, Clock.fixed(START, ZoneOffset.UTC));
        when(reservationService.getChargerAvailability(1L, historical, END))
                .thenAnswer(call -> validator.getChargerAvailability(1L, historical, END));

        mvc.perform(get(PATH + "/1/reservations").param("rangeStart", historical.toString())
                        .param("rangeEnd", END.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("rangeStart is outside the supported timestamp range."));
        verifyNoInteractions(chargerRepository, reservations);
    }

    @Test
    void mapsMissingChargerToNotFound() throws Exception {
        when(reservationService.getChargerAvailability(1L, START, END)).thenThrow(new ChargerNotFoundException(1L));

        mvc.perform(get(PATH + "/1/reservations").param("rangeStart", START.toString())
                        .param("rangeEnd", END.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Charger not found."));
    }
}
