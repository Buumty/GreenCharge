package pl.greencharge.reservation.web.exception;

public final class RequestProtectionException extends RuntimeException {

    public RequestProtectionException() {
        super("Required request protection header is missing or invalid.");
    }
}
