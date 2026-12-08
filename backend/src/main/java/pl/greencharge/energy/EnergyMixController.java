package pl.greencharge.energy;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

import java.util.List;

@RestController
public class EnergyMixController {

    private final EnergyMixService service;

    public EnergyMixController(EnergyMixService service) {
        this.service = service;
    }

    @GetMapping("/api/energy-mix")
    public List<DailyEnergyMix> getEnergyMix() {
        return service.getEnergyMix();
    }

    @ExceptionHandler(RestClientException.class)
    ProblemDetail handleUpstreamFailure() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY, "Energy mix data is temporarily unavailable.");
    }
}
