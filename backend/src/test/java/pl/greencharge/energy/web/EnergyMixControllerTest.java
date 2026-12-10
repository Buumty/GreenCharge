package pl.greencharge.energy.web;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.ResourceAccessException;
import pl.greencharge.charger.business.ChargerService;
import pl.greencharge.charger.web.ChargerController;
import pl.greencharge.energy.business.EnergyMixService;
import pl.greencharge.energy.dto.DailyEnergyMix;
import pl.greencharge.reservation.business.ReservationService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EnergyMixControllerTest {

    private final EnergyMixService service = mock(EnergyMixService.class);
    private final ChargerService chargerService = mock(ChargerService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new EnergyMixController(service),
                    new ChargerController(chargerService, mock(ReservationService.class)))
            .setControllerAdvice(new EnergyExceptionHandler())
            .build();

    @Test
    void returnsThreeDaysAsJson() throws Exception {
        LocalDate today = LocalDate.parse("2026-12-08");
        when(service.getEnergyMix()).thenReturn(List.of(
                new DailyEnergyMix(today, Map.of("wind", new BigDecimal("65.00")),
                        new BigDecimal("65.00"), 1, 48),
                new DailyEnergyMix(today.plusDays(1), Map.of(), null, 0, 48),
                new DailyEnergyMix(today.plusDays(2), Map.of(), null, 0, 48)));

        mvc.perform(get("/api/energy-mix"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        [
                          {"date":"2026-12-08","generationMix":{"wind":65.00},
                           "cleanEnergyPercentage":65.00,"availableIntervals":1,"expectedIntervals":48},
                          {"date":"2026-12-09","generationMix":{},
                           "cleanEnergyPercentage":null,"availableIntervals":0,"expectedIntervals":48},
                          {"date":"2026-12-10","generationMix":{},
                           "cleanEnergyPercentage":null,"availableIntervals":0,"expectedIntervals":48}
                        ]
                        """));
    }

    @Test
    void returnsBadGatewayWithoutTechnicalDetailsWhenApiIsUnavailable() throws Exception {
        when(service.getEnergyMix()).thenThrow(new ResourceAccessException("Internal upstream connection details"));

        mvc.perform(get("/api/energy-mix"))
                .andExpect(status().isBadGateway())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().json("""
                        {"status":502,"detail":"Energy mix data is temporarily unavailable."}
                        """))
                .andExpect(content().string(not(containsString("Internal upstream connection details"))));
    }

    @Test
    void propagatesUnexpectedIllegalArgumentException() {
        var exception = new IllegalArgumentException("Internal validation details");
        when(service.getEnergyMix()).thenThrow(exception);

        assertThatExceptionOfType(ServletException.class)
                .isThrownBy(() -> mvc.perform(get("/api/energy-mix")))
                .withCause(exception);
    }

    @Test
    void doesNotHandleUpstreamFailureFromChargerController() {
        var exception = new ResourceAccessException("Internal charger failure");
        when(chargerService.getChargers()).thenThrow(exception);

        assertThatExceptionOfType(ServletException.class)
                .isThrownBy(() -> mvc.perform(get("/api/chargers")))
                .withCause(exception);
    }
}
