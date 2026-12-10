package bg.veloroute.importer;

/** A latitude/longitude rectangle: the area the importer keeps. */
public record BoundingBox(double minLat, double minLon, double maxLat, double maxLon) {

    /** Sofia plus the Vitosha foothills (for routes such as Бояна). */
    public static final BoundingBox SOFIA = new BoundingBox(42.55, 23.18, 42.80, 23.48);

    public BoundingBox {
        if (!(minLat < maxLat) || !(minLon < maxLon)) {
            throw new IllegalArgumentException("Empty bounding box: " + minLat + "," + minLon + " – " + maxLat + "," + maxLon);
        }
    }

    /** Parses {@code "minLat,minLon,maxLat,maxLon"}. */
    public static BoundingBox parse(String text) {
        String[] parts = text.split(",");
        if (parts.length != 4) {
            throw new IllegalArgumentException("Expected minLat,minLon,maxLat,maxLon but got: " + text);
        }
        return new BoundingBox(Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim()),
                Double.parseDouble(parts[2].trim()), Double.parseDouble(parts[3].trim()));
    }

    public boolean contains(double lat, double lon) {
        return lat >= minLat && lat <= maxLat && lon >= minLon && lon <= maxLon;
    }

    public BoundingBox expandedBy(double degrees) {
        return new BoundingBox(minLat - degrees, minLon - degrees, maxLat + degrees, maxLon + degrees);
    }
}
