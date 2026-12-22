package bg.veloroute.backend.routing;

/** No route between the two points for the chosen profile. */
public class NoRouteException extends RuntimeException {

    private final boolean pushingWouldHelp;

    public NoRouteException(String message, boolean pushingWouldHelp) {
        super(message);
        this.pushingWouldHelp = pushingWouldHelp;
    }

    /** True when the request did not allow pushing; a route with short pushing may exist. */
    public boolean pushingWouldHelp() {
        return pushingWouldHelp;
    }
}
