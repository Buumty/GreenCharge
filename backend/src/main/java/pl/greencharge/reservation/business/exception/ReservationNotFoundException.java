package pl.greencharge.reservation.business.exception;

public class ReservationNotFoundException extends RuntimeException {

    public ReservationNotFoundException() {
        super("Reservation not found.");
    }
}
