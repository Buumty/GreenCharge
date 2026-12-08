package pl.greencharge.energy;

import java.util.List;

public record GenerationResponse(List<GenerationInterval> data) {
}
