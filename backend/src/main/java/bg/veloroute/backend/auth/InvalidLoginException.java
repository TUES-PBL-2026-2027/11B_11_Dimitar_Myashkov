package bg.veloroute.backend.auth;

/** Wrong e-mail or password; the message does not say which. */
public class InvalidLoginException extends RuntimeException {

    public InvalidLoginException() {
        super("Wrong e-mail or password.");
    }
}
