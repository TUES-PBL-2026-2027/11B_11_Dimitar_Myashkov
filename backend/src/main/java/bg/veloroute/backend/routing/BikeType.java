package bg.veloroute.backend.routing;

import bg.veloroute.core.profile.Profiles;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.Locale;

/** The bike profiles a client can ask for; written in lower case in the API ({@code city}). */
public enum BikeType {
    CITY,
    MOUNTAIN,
    CARGO;

    public RoutingProfile profile(boolean allowPushing) {
        return Profiles.create(apiName(), allowPushing);
    }

    public String apiName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** {@code city}, {@code CITY} → {@link #CITY}. */
    public static BikeType parse(String text) {
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown profile '" + text + "'; expected city, mountain or cargo");
        }
    }
}
