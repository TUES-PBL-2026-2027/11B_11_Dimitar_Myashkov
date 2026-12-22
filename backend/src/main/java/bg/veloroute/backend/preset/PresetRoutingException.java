package bg.veloroute.backend.preset;

/** A preset's waypoints do not give a usable route; the message says why and which preset. */
public class PresetRoutingException extends RuntimeException {

    public PresetRoutingException(String message) {
        super(message);
    }
}
