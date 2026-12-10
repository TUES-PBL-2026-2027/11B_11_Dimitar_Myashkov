package bg.veloroute.core.profile;

import bg.veloroute.core.graph.Surface;

/** City bike: prefers asphalt and bike lanes, dislikes cobblestones and dirt. */
public final class CityProfile extends BikeProfile {

    public CityProfile() {
        this(true);
    }

    public CityProfile(boolean allowPushing) {
        super(allowPushing);
    }

    @Override
    public String name() {
        return "city";
    }

    @Override
    protected double surfaceFactor(Surface surface) {
        return switch (surface) {
            case PAVED -> 1.0;
            case SETT -> 1.3;
            case GRAVEL -> 1.4;
            case DIRT -> 1.8;
            case SAND -> 2.5;
            case UNKNOWN -> 1.1;
        };
    }
}
