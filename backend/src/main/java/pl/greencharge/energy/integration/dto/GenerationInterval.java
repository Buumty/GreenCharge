package pl.greencharge.energy.integration.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public record GenerationInterval(
        @JsonFormat(pattern = "uuuu-MM-dd'T'HH:mmX") Instant from,
        @JsonFormat(pattern = "uuuu-MM-dd'T'HH:mmX") Instant to,
        @JsonProperty("generationmix") List<FuelShare> generationMix
) {
}
