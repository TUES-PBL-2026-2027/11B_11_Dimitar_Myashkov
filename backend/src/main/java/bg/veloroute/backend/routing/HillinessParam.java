package bg.veloroute.backend.routing;

import bg.veloroute.core.routing.Hilliness;

import java.util.Locale;

/** Parses the {@code hills} parameter: {@code flat}, {@code some} or {@code hilly} (as in the console). */
public final class HillinessParam {

    private HillinessParam() {
    }

    public static Hilliness parse(String text) {
        return switch (text.trim().toLowerCase(Locale.ROOT)) {
            case "flat" -> Hilliness.FLAT;
            case "some", "some_hills" -> Hilliness.SOME_HILLS;
            case "hilly" -> Hilliness.HILLY;
            default -> throw new IllegalArgumentException(
                    "Unknown hilliness '" + text + "'; expected flat, some or hilly");
        };
    }

    public static String apiName(Hilliness hilliness) {
        return switch (hilliness) {
            case FLAT -> "flat";
            case SOME_HILLS -> "some";
            case HILLY -> "hilly";
        };
    }
}
