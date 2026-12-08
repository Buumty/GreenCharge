package pl.greencharge.reservation;

public class ReservationConflictException extends RuntimeException {

    public ReservationConflictException() {
        super("The charger is already reserved for the requested time.");
    }
}
