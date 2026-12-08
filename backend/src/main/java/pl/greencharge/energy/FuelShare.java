package pl.greencharge.energy;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

public record FuelShare(String fuel, @JsonProperty("perc") BigDecimal percentage) {
}
