package bg.veloroute.backend.saved;

/** No saved route with this id belongs to the signed-in user. */
public class SavedRouteNotFoundException extends RuntimeException {

    public SavedRouteNotFoundException(long id) {
        super("No saved route " + id + ".");
    }
}
