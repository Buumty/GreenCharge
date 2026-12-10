package pl.greencharge.energy.integration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import pl.greencharge.energy.integration.dto.GenerationInterval;
import pl.greencharge.energy.integration.dto.GenerationResponse;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

@Component
public class CarbonIntensityClient {

    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm'Z'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private final RestClient restClient;

    @Autowired
    public CarbonIntensityClient(@Value("${carbon-intensity.base-url}") String baseUrl) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    CarbonIntensityClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public List<GenerationInterval> getGeneration(Instant from, Instant to) {
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException(
                    "Generation start must be before end"
            );
        }

        String fromTimestamp = formatTimestamp(from);
        String toTimestamp = formatTimestamp(to);

        GenerationResponse response = restClient.get()
                .uri(builder -> builder.pathSegment("generation", fromTimestamp, toTimestamp).build())
                .retrieve()
                .body(GenerationResponse.class);

        if (response == null || response.data() == null) {
            throw new RestClientException("Carbon Intensity API response is missing generation data");
        }

        return response.data();
    }

    private static String formatTimestamp(Instant timestamp) {
        if (!timestamp.equals(timestamp.truncatedTo(ChronoUnit.MINUTES))) {
            throw new IllegalArgumentException("Generation timestamps must be aligned to whole minutes");
        }
        return TIMESTAMP_FORMAT.format(timestamp);
    }
}
