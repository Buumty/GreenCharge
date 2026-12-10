package pl.greencharge.energy.integration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import pl.greencharge.energy.integration.dto.FuelShare;
import pl.greencharge.energy.integration.dto.GenerationInterval;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CarbonIntensityClientTest {

    private static final String BASE_URL = "https://carbon-intensity.example";
    private static final String GENERATION_URL = BASE_URL + "/generation/2026-12-07T00:00Z/2026-12-07T01:00Z";
    private static final Instant FROM = Instant.parse("2026-12-07T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-07T01:00:00Z");

    private MockRestServiceServer server;
    private CarbonIntensityClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CarbonIntensityClient(builder.build());
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void requestsUtcMinuteTimestampsAndDeserializesGenerationMix() {
        expectGeneration(withSuccess("""
                {"data":[
                    {"from":"2026-12-07T00:00Z","to":"2026-12-07T00:30Z",
                     "generationmix":[{"fuel":"wind","perc":27.20},{"fuel":"gas","perc":47.5}]},
                    {"from":"2026-12-07T00:30Z","to":"2026-12-07T01:00Z","generationmix":[]}
                ]}
                """, MediaType.APPLICATION_JSON));

        assertThat(client.getGeneration(FROM, TO)).containsExactly(
                new GenerationInterval(FROM, FROM.plusSeconds(1800), List.of(
                        new FuelShare("wind", new BigDecimal("27.20")),
                        new FuelShare("gas", new BigDecimal("47.5")))),
                new GenerationInterval(FROM.plusSeconds(1800), TO, List.of()));
    }

    @Test
    void returnsOnlyAvailableIntervalsFromIncompleteResponse() {
        expectGeneration(withSuccess("""
                {"data":[
                    {"from":"2026-12-07T00:00Z","to":"2026-12-07T00:30Z","generationmix":[]}
                ]}
                """, MediaType.APPLICATION_JSON));

        assertThat(client.getGeneration(FROM, TO))
                .containsExactly(new GenerationInterval(FROM, FROM.plusSeconds(1800), List.of()));
    }

    @Test
    void preservesResponseOrderAndKeepsIntervalsOutsideRequestedRange() {
        Instant afterRange = TO.plusSeconds(1800);
        Instant beforeRange = FROM.minusSeconds(1800);
        expectGeneration(withSuccess("""
                {"data":[
                    {"from":"2026-12-07T01:00Z","to":"2026-12-07T01:30Z","generationmix":[]},
                    {"from":"2026-12-06T23:30Z","to":"2026-12-07T00:00Z","generationmix":[]}
                ]}
                """, MediaType.APPLICATION_JSON));

        assertThat(client.getGeneration(FROM, TO)).containsExactly(
                new GenerationInterval(TO, afterRange, List.of()),
                new GenerationInterval(beforeRange, FROM, List.of()));
    }

    @Test
    void returnsEmptyListForEmptyDataArray() {
        expectGeneration(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        assertThat(client.getGeneration(FROM, TO)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"BAD_REQUEST", "INTERNAL_SERVER_ERROR"})
    void propagatesHttpError(HttpStatus status) {
        expectGeneration(withStatus(status));

        assertThatExceptionOfType(RestClientResponseException.class)
                .isThrownBy(() -> client.getGeneration(FROM, TO))
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(status));
    }

    @Test
    void rejectsMalformedJson() {
        expectGeneration(withSuccess("{\"data\":[", MediaType.APPLICATION_JSON));

        assertThatExceptionOfType(RestClientException.class)
                .isThrownBy(() -> client.getGeneration(FROM, TO));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"data\":null}", ""})
    void rejectsMissingOrNullDataAndEmptyBody(String body) {
        expectGeneration(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatExceptionOfType(RestClientException.class)
                .isThrownBy(() -> client.getGeneration(FROM, TO))
                .withMessageContaining("missing generation data");
    }

    @Test
    void propagatesTimeout() {
        expectGeneration(withException(new SocketTimeoutException("Read timed out")));

        assertThatExceptionOfType(ResourceAccessException.class)
                .isThrownBy(() -> client.getGeneration(FROM, TO))
                .withCauseInstanceOf(SocketTimeoutException.class);
    }

    @Test
    void rejectsBoundariesWithSecondsOrNanosecondsBeforeSendingRequest() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> client.getGeneration(FROM.plusSeconds(1), TO));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> client.getGeneration(FROM, TO.plusNanos(1)));
    }

    @Test
    void rejectsInvalidDateRangeBeforeSendingRequest() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> client.getGeneration(TO, FROM));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> client.getGeneration(FROM, FROM));
    }

    private void expectGeneration(ResponseCreator response) {
        server.expect(requestTo(GENERATION_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(response);
    }
}
