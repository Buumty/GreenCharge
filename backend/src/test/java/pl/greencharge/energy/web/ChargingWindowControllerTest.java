package pl.greencharge.energy.web;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.ResourceAccessException;
import pl.greencharge.energy.business.ChargingWindowService;
import pl.greencharge.energy.business.exception.InvalidChargingDurationException;
import pl.greencharge.energy.dto.ChargingWindow;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChargingWindowControllerTest {

    private static final String PATH = "/api/charging-window";
    private static final String INVALID_PARAMETER = "The hours parameter is required and must be an integer.";

    private final ChargingWindowService service = mock(ChargingWindowService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ChargingWindowController(service))
            .setControllerAdvice(new EnergyExceptionHandler())
            .build();

    @Test
    void returnsChargingWindowAsJson() throws Exception {
        when(service.findBestWindow(2)).thenReturn(Optional.of(new ChargingWindow(
                Instant.parse("2026-12-09T10:00:00Z"), Instant.parse("2026-12-09T12:00:00Z"),
                2, new BigDecimal("77.50"))));

        mvc.perform(get(PATH).param("hours", "2"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"from":"2026-12-09T10:00:00Z","to":"2026-12-09T12:00:00Z",
                         "durationHours":2,"cleanEnergyPercentage":77.50}
                        """));
    }

    @Test
    void returnsBadRequestForUnsupportedDuration() throws Exception {
        when(service.findBestWindow(7)).thenThrow(new InvalidChargingDurationException());

        expectProblem(mvc.perform(get(PATH).param("hours", "7")),
                400, "Charging duration must be between 1 and 6 hours.");
    }

    @Test
    void propagatesUnexpectedIllegalArgumentException() {
        var exception = new IllegalArgumentException("Internal validation details");
        when(service.findBestWindow(2)).thenThrow(exception);

        assertThatExceptionOfType(ServletException.class)
                .isThrownBy(() -> mvc.perform(get(PATH).param("hours", "2")))
                .withCause(exception);
    }

    @Test
    void returnsBadRequestWhenHoursIsMissing() throws Exception {
        expectProblem(mvc.perform(get(PATH)), 400, INVALID_PARAMETER);
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "invalid-hours"})
    void returnsBadRequestWhenHoursIsNotAnInteger(String hours) throws Exception {
        expectProblem(mvc.perform(get(PATH).param("hours", hours)), 400, INVALID_PARAMETER)
                .andExpect(content().string(not(containsString(hours))));
        verifyNoInteractions(service);
    }

    @Test
    void returnsNotFoundWhenThereIsNoCompleteWindow() throws Exception {
        when(service.findBestWindow(2)).thenReturn(Optional.empty());

        expectProblem(mvc.perform(get(PATH).param("hours", "2")),
                404, "No continuous charging window is available for the requested duration.");
    }

    @Test
    void returnsBadGatewayWithoutTechnicalDetailsWhenApiIsUnavailable() throws Exception {
        when(service.findBestWindow(2)).thenThrow(new ResourceAccessException("Internal upstream connection details"));

        expectProblem(mvc.perform(get(PATH).param("hours", "2")),
                502, "Energy mix data is temporarily unavailable.")
                .andExpect(content().string(not(containsString("Internal upstream connection details"))));
    }

    private static ResultActions expectProblem(ResultActions result, int statusCode, String detail) throws Exception {
        return result.andExpect(status().is(statusCode))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(statusCode))
                .andExpect(jsonPath("$.detail").value(detail));
    }
}
