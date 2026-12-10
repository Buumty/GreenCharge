package pl.greencharge.energy.integration.dto;

import java.util.List;

public record GenerationResponse(List<GenerationInterval> data) {
}
