package pl.greencharge.reservation.web;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootContextLoader;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pl.greencharge.charger.business.exception.ChargerNotFoundException;
import pl.greencharge.charger.persistence.Charger;
import pl.greencharge.charger.persistence.ChargerRepository;
import pl.greencharge.identity.AnonymousUserService;
import pl.greencharge.reservation.business.ReservationService;
import pl.greencharge.reservation.business.exception.ReservationConflictException;
import pl.greencharge.reservation.business.exception.ReservationNotFoundException;
import pl.greencharge.reservation.dto.CreateReservationRequest;
import pl.greencharge.reservation.dto.ReservationResponse;
import pl.greencharge.reservation.persistence.ReservationRepository;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.json.JsonCompareMode.STRICT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(classes = ReservationControllerTest.MvcConfiguration.class, loader = SpringBootContextLoader.class)
class ReservationControllerTest {

    private static final String PATH = "/api/reservations";
    private static final String PROTECTION = "X-GreenCharge-Request";
    private static final UUID USER_ID = UUID.fromString("123e4567-e89b-42d3-a456-426614174000");
    private static final Instant START = Instant.parse("2026-12-09T12:00:00Z");
    private static final Instant END = Instant.parse("2026-12-09T14:00:00Z");
    private static final CreateReservationRequest REQUEST = new CreateReservationRequest(1L, START, 2);
    private static final ReservationResponse RESPONSE = new ReservationResponse(7L, 1L, START, END, 2);
    private static final String REQUEST_JSON = """
            {"chargerId":1,"startAt":"2026-12-09T12:00:00Z","durationHours":2}
            """;
    private static final String RESPONSE_JSON = """
            {"id":7,"chargerId":1,"startAt":"2026-12-09T12:00:00Z","endAt":"2026-12-09T14:00:00Z","durationHours":2}
            """;

    @TestConfiguration(proxyBeanMethods = false)
    @ImportAutoConfiguration({JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
            WebMvcAutoConfiguration.class})
    @Import({ReservationController.class, ReservationHttpConfiguration.class, ReservationExceptionHandler.class})
    static class MvcConfiguration {
    }

    @MockitoBean
    private ReservationService reservationService;

    @MockitoBean
    private AnonymousUserService anonymousUserService;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private FilterRegistrationBean<Filter> reservationCacheControl;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(reservationCacheControl.getFilter(), reservationCacheControl.getUrlPatterns()
                        .toArray(String[]::new))
                .alwaysExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .build();
    }

    @Test
    void returnsOwnReservationsWithoutProtectionHeader() throws Exception {
        identifyUser();
        when(reservationService.getMyReservations(USER_ID)).thenReturn(List.of(RESPONSE));

        mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(content().json("[" + RESPONSE_JSON + "]", STRICT));
        verify(reservationService).getMyReservations(USER_ID);
    }

    @Test
    void returnsEmptyListAndPreservesCookiesFromIdentityService() throws Exception {
        when(anonymousUserService.resolveUserId(any(), any())).thenAnswer(call -> {
            HttpServletResponse response = call.getArgument(1);
            response.addHeader(HttpHeaders.SET_COOKIE, "other=kept; Path=/");
            return new AnonymousUserService(false).resolveUserId(call.getArgument(0), response);
        });
        when(reservationService.getMyReservations(any())).thenReturn(List.of());

        var result = mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(content().json("[]", STRICT)).andReturn();

        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).satisfiesExactly(
                value -> assertThat(value).isEqualTo("other=kept; Path=/"),
                value -> assertThat(value).startsWith("greencharge_user=").contains("HttpOnly"));
    }

    @Test
    void createsUsingIdentityServiceAndActualJacksonIntegerConfiguration() throws Exception {
        assertThat(jsonMapper.isEnabled(DeserializationFeature.ACCEPT_FLOAT_AS_INT)).isFalse();
        assertThat(context.getBeansOfType(DataSource.class)).isEmpty();
        identifyUser();
        when(reservationService.createReservation(USER_ID, REQUEST)).thenReturn(RESPONSE);

        mvc.perform(protectedPost(REQUEST_JSON).param("userId", "untrusted")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer untrusted"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(content().json(RESPONSE_JSON, STRICT));
        verify(reservationService).createReservation(USER_ID, REQUEST);
    }

    @Test
    void cancelsOwnedReservationWithNoContent() throws Exception {
        identifyUser();

        mvc.perform(delete(PATH + "/7").header(PROTECTION, "true"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        verify(reservationService).cancelReservation(USER_ID, 7L);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{",
            "{\"chargerId\":1,\"startAt\":\"not-an-instant\",\"durationHours\":2}",
            "{\"chargerId\":1,\"startAt\":\"2026-12-09T12:00:00Z\",\"durationHours\":2.5}",
            "{\"chargerId\":1,\"startAt\":\"2026-12-09T12:00:00Z\",\"durationHours\":2.0}",
            "{\"chargerId\":1.5,\"startAt\":\"2026-12-09T12:00:00Z\",\"durationHours\":2}"
    })
    void rejectsMalformedJsonInstantsAndFloatingPointIntegersBeforeCallingServices(String body) throws Exception {
        expectProblem(mvc.perform(protectedPost(body)), 400, "Invalid reservation request.")
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.message").doesNotExist())
                .andExpect(jsonPath("$.trace").doesNotExist());
        verifyNoInteractions(anonymousUserService, reservationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"chargerId\":1,\"startAt\":\"2026-12-09T12:00:00Z\"}",
            "{\"chargerId\":1,\"startAt\":\"2026-12-09T12:00:00Z\",\"durationHours\":null}",
            "{\"chargerId\":1,\"startAt\":\"2026-12-09T12:00:00Z\",\"durationHours\":7}"
    })
    void returnsSpecificMessageForMissingNullOrOutOfRangeDuration(String body) throws Exception {
        identifyUser();
        var validator = new ReservationService(mock(ChargerRepository.class), mock(ReservationRepository.class),
                Clock.fixed(START.minusSeconds(1), ZoneOffset.UTC));
        when(reservationService.createReservation(eq(USER_ID), any())).thenAnswer(call ->
                validator.createReservation(call.getArgument(0), call.getArgument(1)));

        expectProblem(mvc.perform(protectedPost(body)), 400, "durationHours must be between 1 and 6.");
    }

    @Test
    void returnsSpecificMessageForReservationStartingInThePast() throws Exception {
        identifyUser();
        ChargerRepository chargers = mock(ChargerRepository.class);
        ReservationRepository reservations = mock(ReservationRepository.class);
        Charger charger = mock(Charger.class);
        when(chargers.findByIdForUpdate(1L)).thenReturn(Optional.of(charger));
        var validator = new ReservationService(chargers, reservations,
                Clock.fixed(START.plusSeconds(1), ZoneOffset.UTC));
        when(reservationService.createReservation(eq(USER_ID), any())).thenAnswer(call ->
                validator.createReservation(call.getArgument(0), call.getArgument(1)));

        expectProblem(mvc.perform(protectedPost(REQUEST_JSON)), 400, "startAt must not be in the past.");
        verifyNoInteractions(reservations);
    }

    @Test
    void rejectsMalformedReservationIdBeforeCallingServices() throws Exception {
        expectProblem(mvc.perform(delete(PATH + "/bad-id").header(PROTECTION, "true")),
                400, "Invalid or missing request parameter.");
        verifyNoInteractions(anonymousUserService, reservationService);
    }

    @Test
    void mapsMissingChargerToNotFound() throws Exception {
        identifyUser();
        when(reservationService.createReservation(USER_ID, REQUEST)).thenThrow(new ChargerNotFoundException(1L));

        expectProblem(mvc.perform(protectedPost(REQUEST_JSON)), 404, "Charger not found.");
    }

    @Test
    void hidesWhetherMissingReservationBelongsToAnotherUser() throws Exception {
        identifyUser();
        doThrow(new ReservationNotFoundException()).when(reservationService).cancelReservation(USER_ID, 7L);

        expectProblem(mvc.perform(delete(PATH + "/7").header(PROTECTION, "true")), 404, "Reservation not found.");
    }

    @Test
    void mapsOverlappingReservationToConflict() throws Exception {
        identifyUser();
        when(reservationService.createReservation(USER_ID, REQUEST)).thenThrow(new ReservationConflictException());

        expectProblem(mvc.perform(protectedPost(REQUEST_JSON)), 409,
                "The charger is already reserved for the requested time.");
    }

    @ParameterizedTest
    @ValueSource(strings = {REQUEST_JSON, "{"})
    void rejectsUnprotectedPostBeforeDeserializingBody(String body) throws Exception {
        expectForbidden(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void rejectsUnprotectedDelete() throws Exception {
        expectForbidden(delete(PATH + "/7"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "True", "true, true"})
    void rejectsWrongOrCombinedProtectionHeaderValue(String value) throws Exception {
        expectForbidden(post(PATH).contentType(MediaType.APPLICATION_JSON).content(REQUEST_JSON)
                .header(PROTECTION, value));
    }

    @Test
    void rejectsRepeatedProtectionHeaderEvenWithIdenticalValues() throws Exception {
        expectForbidden(delete(PATH + "/7").header(PROTECTION, "true", "true"));
    }

    @Test
    void requiresJsonContentTypeAndStillPreventsCaching() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(REQUEST_JSON)
                        .header(PROTECTION, "true"))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(anonymousUserService, reservationService);
    }

    @Test
    void rejectsCorsPreflightFromUntrustedOrigin() throws Exception {
        mvc.perform(options(PATH).header(HttpHeaders.ORIGIN, "https://untrusted.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type, " + PROTECTION))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        verifyNoInteractions(anonymousUserService, reservationService);
    }

    @Test
    void leavesUnexpectedRuntimeFailureUnhandled() {
        identifyUser();
        when(reservationService.getMyReservations(USER_ID)).thenThrow(new IllegalArgumentException("internal failure"));

        assertThatThrownBy(() -> mvc.perform(get(PATH))).hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    private void identifyUser() {
        when(anonymousUserService.resolveUserId(any(), any())).thenReturn(USER_ID);
    }

    private static MockHttpServletRequestBuilder protectedPost(String body) {
        return post(PATH).contentType(MediaType.APPLICATION_JSON).content(body).header(PROTECTION, "true");
    }

    private void expectForbidden(MockHttpServletRequestBuilder request) throws Exception {
        expectProblem(mvc.perform(request), 403, "Required request protection header is missing or invalid.")
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        verifyNoInteractions(anonymousUserService, reservationService);
    }

    private static ResultActions expectProblem(ResultActions result, int statusCode, String detail) throws Exception {
        return result.andExpect(status().is(statusCode))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.status").value(statusCode))
                .andExpect(jsonPath("$.detail").value(detail));
    }
}
