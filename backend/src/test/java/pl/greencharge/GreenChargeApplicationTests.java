package pl.greencharge;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import pl.greencharge.support.PostgresIntegrationTest;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class GreenChargeApplicationTests extends PostgresIntegrationTest {

    private static final String RESERVATIONS = "/api/reservations";
    private static final String PROTECTION = "X-GreenCharge-Request";
    private static final String CREATE_BODY = """
            {"chargerId":1,"startAt":"2026-03-29T00:30:00Z","durationHours":2}
            """;

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper json;

    @Test
    void servesReservationLifecycleOverHttp() throws Exception {
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            var chargers = send(http, request("/api/chargers").GET());
            assertThat(chargers.statusCode()).isEqualTo(200);
            assertThat(json.readTree(chargers.body()).size()).isEqualTo(3);

            var initial = send(http, request(RESERVATIONS).GET());
            assertThat(initial.statusCode()).isEqualTo(200);
            assertThat(json.readTree(initial.body()).size()).isZero();
            assertThat(initial.headers().firstValue("Cache-Control")).contains("no-store");
            String ownerCookie = identityCookie(initial);
            var repeated = send(http, request(RESERVATIONS).header("Cookie", ownerCookie).GET());
            assertThat(repeated.statusCode()).isEqualTo(200);
            assertThat(repeated.headers().allValues("Set-Cookie")).isEmpty();

            var rejected = send(http, create(ownerCookie));
            assertThat(rejected.statusCode()).isEqualTo(403);
            assertThat(rejected.headers().allValues("Set-Cookie")).isEmpty();
            var created = send(http, create(ownerCookie).header(PROTECTION, "true"));
            assertThat(created.statusCode()).isEqualTo(201);
            long id = json.readTree(created.body()).get("id").asLong();
            assertThat(id).isPositive();

            var owned = send(http, request(RESERVATIONS).header("Cookie", ownerCookie).GET());
            assertThat(owned.statusCode()).isEqualTo(200);
            assertThat(json.readTree(owned.body()).size()).isEqualTo(1);
            assertThat(json.readTree(owned.body()).get(0).get("id").asLong()).isEqualTo(id);

            var other = send(http, request(RESERVATIONS).GET());
            assertThat(other.statusCode()).isEqualTo(200);
            assertThat(json.readTree(other.body()).size()).isZero();
            String otherCookie = identityCookie(other);
            assertThat(otherCookie).isNotEqualTo(ownerCookie);
            assertThat(send(http, cancel(id, otherCookie)).statusCode()).isEqualTo(404);
            assertThat(send(http, cancel(id, ownerCookie)).statusCode()).isEqualTo(204);

            var afterCancellation = send(http, request(RESERVATIONS).header("Cookie", ownerCookie).GET());
            assertThat(afterCancellation.statusCode()).isEqualTo(200);
            assertThat(json.readTree(afterCancellation.body()).size()).isZero();
            assertThat(jdbc.queryForObject("select count(*) from reservations", Long.class)).isZero();
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
    }

    private HttpRequest.Builder create(String cookie) {
        return request(RESERVATIONS).header("Cookie", cookie).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(CREATE_BODY));
    }

    private HttpRequest.Builder cancel(long id, String cookie) {
        return request(RESERVATIONS + "/" + id).header("Cookie", cookie).header(PROTECTION, "true").DELETE();
    }

    private static HttpResponse<String> send(HttpClient http, HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String identityCookie(HttpResponse<String> response) {
        String header = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(header).startsWith("greencharge_user=").contains("HttpOnly");
        return header.substring(0, header.indexOf(';'));
    }
}
