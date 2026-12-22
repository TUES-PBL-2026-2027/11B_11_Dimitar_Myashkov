package bg.veloroute.backend.user;

/** What a user may do; stored by name in {@code users.role}. */
public enum Role {
    USER,
    /** Also approves and closes obstacle reports and manages preset routes. */
    MODERATOR
}
