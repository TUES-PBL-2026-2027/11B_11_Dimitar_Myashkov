package bg.veloroute.backend.routing;

/** A point given as {@code lat,lon} in WGS 84, e.g. {@code 42.6977,23.3219}. */
public record LatLon(double lat, double lon) {

    public LatLon {
        if (!(lat >= -90 && lat <= 90) || !(lon >= -180 && lon <= 180)) {
            throw new IllegalArgumentException("Coordinates out of range: " + lat + "," + lon);
        }
    }

    public static LatLon parse(String text) {
        String[] parts = text.split(",");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Expected 'lat,lon', got '" + text + "'");
        }
        try {
            return new LatLon(Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected 'lat,lon', got '" + text + "'");
        }
    }
}
