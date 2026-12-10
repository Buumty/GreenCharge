package pl.greencharge.charger.business.exception;

public class ChargerNotFoundException extends RuntimeException {

    public ChargerNotFoundException(Long chargerId) {
        super("Charger not found: " + chargerId);
    }
}
