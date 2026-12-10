package pl.greencharge.reservation;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import pl.greencharge.charger.business.exception.ChargerNotFoundException;
import pl.greencharge.charger.web.ChargerController;

@RestControllerAdvice(assignableTypes = {ReservationController.class, ChargerController.class})
public class ReservationExceptionHandler {

    @ExceptionHandler(ReservationService.InvalidInputException.class)
    ProblemDetail handleInvalidInput(ReservationService.InvalidInputException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadableRequest() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid reservation request.");
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ProblemDetail handleInvalidParameter() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid or missing request parameter.");
    }

    @ExceptionHandler(ChargerNotFoundException.class)
    ProblemDetail handleMissingCharger() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Charger not found.");
    }

    @ExceptionHandler(ReservationNotFoundException.class)
    ProblemDetail handleMissingReservation() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Reservation not found.");
    }

    @ExceptionHandler(ReservationConflictException.class)
    ProblemDetail handleConflict(ReservationConflictException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(ReservationHttpConfiguration.RequestProtectionException.class)
    ProblemDetail handleRequestProtection() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN, "Required request protection header is missing or invalid.");
    }
}
