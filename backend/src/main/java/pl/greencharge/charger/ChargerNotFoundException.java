package pl.greencharge.charger;

public class ChargerNotFoundException extends RuntimeException {

    public ChargerNotFoundException(Long chargerId) {
        super("Charger not found: " + chargerId);
    }
}
