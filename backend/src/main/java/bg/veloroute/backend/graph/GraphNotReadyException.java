package bg.veloroute.backend.graph;

/** The road graph is still loading (or failed to load), so no route can be computed yet. */
public class GraphNotReadyException extends RuntimeException {

    public GraphNotReadyException(String message) {
        super(message);
    }
}
