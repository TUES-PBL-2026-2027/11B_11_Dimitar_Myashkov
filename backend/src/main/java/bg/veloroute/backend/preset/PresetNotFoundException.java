package bg.veloroute.backend.preset;

public class PresetNotFoundException extends RuntimeException {

    public PresetNotFoundException(long id) {
        super("There is no preset route " + id + ".");
    }
}
