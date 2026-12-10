package bg.veloroute.core.profile;

import java.util.List;

/** Creates bike profiles by the names used in the API and on the command line. */
public final class Profiles {

    public static final List<String> NAMES = List.of("city", "mountain", "cargo");

    private Profiles() {
    }

    /**
     * @param name         {@code city}, {@code mountain} or {@code cargo} (case-insensitive)
     * @param allowPushing {@code false} for strict mode
     */
    public static BikeProfile create(String name, boolean allowPushing) {
        return switch (name.toLowerCase(java.util.Locale.ROOT)) {
            case "city" -> new CityProfile(allowPushing);
            case "mountain" -> new MountainProfile(allowPushing);
            case "cargo" -> new CargoProfile(allowPushing);
            default -> throw new IllegalArgumentException(
                    "Unknown profile '" + name + "'; expected one of " + String.join(", ", NAMES));
        };
    }
}
