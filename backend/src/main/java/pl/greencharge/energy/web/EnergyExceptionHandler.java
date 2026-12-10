package pl.greencharge.energy.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import pl.greencharge.energy.business.exception.ChargingWindowNotFoundException;
import pl.greencharge.energy.business.exception.InvalidChargingDurationException;

@RestControllerAdvice(assignableTypes = {
        ChargingWindowController.class,
        EnergyMixController.class
})
public class EnergyExceptionHandler {

    @ExceptionHandler(InvalidChargingDurationException.class)
    public ProblemDetail handleInvalidDuration(InvalidChargingDurationException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(ChargingWindowNotFoundException.class)
    public ProblemDetail handleWindowNotFound(ChargingWindowNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ProblemDetail handleInvalidHoursParameter() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "The hours parameter is required and must be an integer.");
    }

    @ExceptionHandler(RestClientException.class)
    public ProblemDetail handleUpstreamFailure() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY, "Energy mix data is temporarily unavailable.");
    }
}
