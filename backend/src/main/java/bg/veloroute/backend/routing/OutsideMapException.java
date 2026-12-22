package bg.veloroute.backend.routing;

/** A requested point lies outside the area the road graph covers. */
public class OutsideMapException extends RuntimeException {

    public OutsideMapException(String message) {
        super(message);
    }
}
