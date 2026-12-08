package pl.greencharge.energy;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
public class ChargingWindowController {

    private final ChargingWindowService service;

    public ChargingWindowController(ChargingWindowService service) {
        this.service = service;
    }

    @GetMapping("/api/charging-window")
    public ResponseEntity<?> getChargingWindow(@RequestParam("hours") int hours) {
        return service.findBestWindow(hours)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.of(ProblemDetail.forStatusAndDetail(
                        HttpStatus.NOT_FOUND, "No continuous charging window is available for the requested duration."))
                        .build());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail handleInvalidDuration() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ChargingWindowService.INVALID_DURATION_MESSAGE);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail handleInvalidHoursParameter() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "The hours parameter is required and must be an integer.");
    }

    @ExceptionHandler(RestClientException.class)
    ProblemDetail handleUpstreamFailure() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY, "Energy mix data is temporarily unavailable.");
    }
}
