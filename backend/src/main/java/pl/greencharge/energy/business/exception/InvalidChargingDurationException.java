package pl.greencharge.energy.business.exception;

public class InvalidChargingDurationException extends RuntimeException {

    public InvalidChargingDurationException() {
        super("Charging duration must be between 1 and 6 hours.");
    }
}
