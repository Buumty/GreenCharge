package pl.greencharge.reservation;

public class ReservationNotFoundException extends RuntimeException {

    public ReservationNotFoundException() {
        super("Reservation not found.");
    }
}
