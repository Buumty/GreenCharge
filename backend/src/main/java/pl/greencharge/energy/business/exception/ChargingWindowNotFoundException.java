package pl.greencharge.energy.business.exception;

public class ChargingWindowNotFoundException extends RuntimeException {

    public ChargingWindowNotFoundException() {
        super("No continuous charging window is available for the requested duration.");
    }
}
