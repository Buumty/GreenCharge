package pl.greencharge.reservation.business.exception;

public class ReservationConflictException extends RuntimeException {

    public ReservationConflictException() {
        super("The charger is already reserved for the requested time.");
    }
}
