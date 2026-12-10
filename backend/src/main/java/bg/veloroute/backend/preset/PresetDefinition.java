package bg.veloroute.backend.preset;

import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.backend.routing.LatLon;

import java.util.List;

/**
 * One preset route as written in {@code presets.json}: the route is found by routing through the
 * waypoints in order (a loop ends where it starts), so only the waypoints have to be written by hand.
 *
 * @param name        unique; renaming a preset makes it a new one
 * @param description optional
 * @param area        optional part of town, e.g. "Витоша"
 * @param profile     city (default), mountain or cargo
 * @param waypoints   at least two, each {@code "lat,lon"} as in the API and as copied from a map
 */
public record PresetDefinition(String name, String description, String area, String profile,
                               List<String> waypoints) {

    static final int MAX_NAME = 120;
    static final int MAX_AREA = 80;
    static final int MAX_WAYPOINTS = 50;

    public PresetDefinition {
        if (name == null || name.isBlank() || name.strip().length() > MAX_NAME) {
            throw new IllegalArgumentException("A preset needs a name of 1–" + MAX_NAME + " characters");
        }
        name = name.strip();
        if (area != null && area.strip().length() > MAX_AREA) {
            throw new IllegalArgumentException(name + ": area longer than " + MAX_AREA + " characters");
        }
        if (waypoints == null || waypoints.size() < 2 || waypoints.size() > MAX_WAYPOINTS) {
            throw new IllegalArgumentException(name + ": 2–" + MAX_WAYPOINTS + " waypoints are needed");
        }
        waypoints = List.copyOf(waypoints);
        description = blankToNull(description);
        area = blankToNull(area);
    }

    public BikeType bike() {
        return profile == null || profile.isBlank() ? BikeType.CITY : BikeType.parse(profile);
    }

    public List<LatLon> points() {
        return waypoints.stream().map(LatLon::parse).toList();
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
