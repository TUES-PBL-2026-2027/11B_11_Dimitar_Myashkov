package bg.veloroute.importer.osm;

import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.BikeAccess;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Translates OpenStreetMap tags into the graph's enums. This is where the tag table of the
 * project document lives; every rule has a test in {@code TagMapperTest}.
 */
public final class TagMapper {

    private static final Set<String> YES = Set.of("yes", "true", "1");
    private static final Set<String> CLOSED = Set.of("no", "private");
    private static final Set<String> BIKE_LANE = Set.of("lane", "track", "opposite_lane", "opposite_track");
    private static final String[] CYCLEWAY_KEYS = {"cycleway", "cycleway:both", "cycleway:left", "cycleway:right"};

    private TagMapper() {
    }

    /** The way type of a routable way, or empty if the way is not part of the road network. */
    public static Optional<WayType> wayType(Map<String, String> tags) {
        String highway = tags.get("highway");
        if (highway == null) {
            return Optional.empty();
        }
        WayType type = switch (highway) {
            case "cycleway" -> WayType.CYCLEWAY;
            case "path", "bridleway" -> WayType.PATH;
            case "footway", "pedestrian" -> WayType.FOOTWAY;
            case "track" -> WayType.TRACK;
            case "residential", "living_street", "service", "unclassified", "road" -> WayType.RESIDENTIAL;
            case "primary", "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link" -> WayType.MAJOR_ROAD;
            case "motorway", "motorway_link", "trunk", "trunk_link" -> WayType.MOTORWAY;
            case "steps" -> WayType.STEPS;
            // construction, proposed, platform, corridor, elevator, raceway, bus_guideway, ...
            default -> null;
        };
        return Optional.ofNullable(type);
    }

    /** Whether bicycles may use the way, from {@code bicycle=*}, falling back to {@code vehicle=*} and {@code access=*}. */
    public static BikeAccess bikeAccess(Map<String, String> tags) {
        String bicycle = tags.get("bicycle");
        if (bicycle != null) {
            return switch (bicycle) {
                case "designated", "official" -> BikeAccess.DESIGNATED;
                case "yes", "permissive", "destination", "customers" -> BikeAccess.YES;
                case "no", "private", "use_sidepath" -> BikeAccess.NO;
                // "dismount": riding not allowed, walking the bike is. Treated like no tag, so a
                // footway becomes "pushing" (forbidden in strict mode).
                default -> BikeAccess.UNKNOWN;
            };
        }
        if (isOneOf(tags.get("vehicle"), CLOSED) || isOneOf(tags.get("access"), CLOSED)) {
            return BikeAccess.NO;
        }
        return BikeAccess.UNKNOWN;
    }

    /** The surface, from {@code surface=*}, falling back to {@code tracktype=*} for tracks. */
    public static Surface surface(Map<String, String> tags) {
        String surface = tags.get("surface");
        if (surface != null) {
            return switch (surface) {
                case "asphalt", "concrete", "concrete:plates", "concrete:lanes", "paved", "paving_stones",
                     "chipseal", "metal", "wood" -> Surface.PAVED;
                case "sett", "cobblestone", "unhewn_cobblestone", "cobblestone:flattened" -> Surface.SETT;
                case "gravel", "fine_gravel", "compacted", "pebblestone", "unpaved", "rock" -> Surface.GRAVEL;
                case "dirt", "ground", "earth", "grass", "mud", "woodchips", "grass_paver" -> Surface.DIRT;
                case "sand" -> Surface.SAND;
                default -> Surface.UNKNOWN;
            };
        }
        String trackType = tags.get("tracktype");
        if (trackType != null) {
            return switch (trackType) {
                case "grade1" -> Surface.PAVED;
                case "grade2" -> Surface.GRAVEL;
                case "grade3", "grade4", "grade5" -> Surface.DIRT;
                default -> Surface.UNKNOWN;
            };
        }
        return Surface.UNKNOWN;
    }

    /** Whether the road has a bike lane or track ({@code cycleway=lane / track} on any side). */
    public static boolean hasBikeLane(Map<String, String> tags) {
        for (String key : CYCLEWAY_KEYS) {
            if (isOneOf(tags.get(key), BIKE_LANE)) {
                return true;
            }
        }
        return false;
    }

    /** Which way bicycles may ride, from {@code oneway}, {@code oneway:bicycle}, contraflow lanes and roundabouts. */
    public static Direction direction(Map<String, String> tags) {
        Direction bicycleOnly = parseOneway(tags.get("oneway:bicycle"));
        if (bicycleOnly != null) {
            return bicycleOnly;
        }
        for (String key : CYCLEWAY_KEYS) {
            String value = tags.get(key);
            if (value != null && value.startsWith("opposite")) {
                return Direction.BOTH; // contraflow lane: bikes may ride against the one-way traffic
            }
        }
        Direction general = parseOneway(tags.get("oneway"));
        if (general != null) {
            return general;
        }
        String junction = tags.get("junction");
        if ("roundabout".equals(junction) || "circular".equals(junction)) {
            return Direction.FORWARD;
        }
        return Direction.BOTH;
    }

    /** Barrier on a node: raised kerbs, single steps and cycle barriers matter; bollards and lowered kerbs do not. */
    public static Barrier barrier(Map<String, String> nodeTags) {
        String barrier = nodeTags.get("barrier");
        String kerb = nodeTags.get("kerb");
        if ("cycle_barrier".equals(barrier)) {
            return Barrier.CYCLE_BARRIER;
        }
        if ("kerb".equals(barrier)) {
            boolean lowered = "lowered".equals(kerb) || "flush".equals(kerb) || "no".equals(kerb);
            return lowered ? Barrier.NONE : Barrier.KERB;
        }
        if ("step".equals(barrier) || "raised".equals(kerb)) {
            return Barrier.KERB;
        }
        return Barrier.NONE;
    }

    /** Bridges and tunnels: the DEM shows the ground or the valley there, not the road, so grade comes from the ends. */
    public static boolean isBridgeOrTunnel(Map<String, String> tags) {
        return isSet(tags.get("bridge")) || isSet(tags.get("tunnel"));
    }

    /** A park area ({@code leisure=park}); paths inside it count as park alleys. */
    public static boolean isPark(Map<String, String> tags) {
        return "park".equals(tags.get("leisure"));
    }

    private static Direction parseOneway(String value) {
        if (value == null) {
            return null;
        }
        if (isOneOf(value, YES)) {
            return Direction.FORWARD;
        }
        if ("-1".equals(value) || "reverse".equals(value)) {
            return Direction.BACKWARD;
        }
        if ("no".equals(value) || "false".equals(value) || "0".equals(value)) {
            return Direction.BOTH;
        }
        return null; // "alternating", "reversible": ignore
    }

    /** Null-safe membership test: {@code Set.of(...).contains(null)} throws. */
    private static boolean isOneOf(String value, Set<String> values) {
        return value != null && values.contains(value);
    }

    private static boolean isSet(String value) {
        return value != null && !"no".equals(value);
    }
}
