package bg.veloroute.backend.auth;

public class EmailTakenException extends RuntimeException {

    public EmailTakenException() {
        super("An account with this e-mail already exists.");
    }
}
