package bg.veloroute.backend.auth;

public class UsernameTakenException extends RuntimeException {

    public UsernameTakenException(String username) {
        super("The username '" + username + "' is already taken.");
    }
}
