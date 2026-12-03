package bg.veloroute.importer.park;

/** A closed ring of lat/lon points (holes are ignored), with a bounding box for a quick reject. */
public final class Polygon {

    private final double[] lats;
    private final double[] lons;
    private final double minLat;
    private final double maxLat;
    private final double minLon;
    private final double maxLon;

    /** @param lats latitudes of the ring; the last point may repeat the first */
    public Polygon(double[] lats, double[] lons) {
        if (lats.length != lons.length || lats.length < 3) {
            throw new IllegalArgumentException("A polygon needs at least 3 points");
        }
        this.lats = lats.clone();
        this.lons = lons.clone();
        double minLa = Double.POSITIVE_INFINITY;
        double maxLa = Double.NEGATIVE_INFINITY;
        double minLo = Double.POSITIVE_INFINITY;
        double maxLo = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < lats.length; i++) {
            minLa = Math.min(minLa, lats[i]);
            maxLa = Math.max(maxLa, lats[i]);
            minLo = Math.min(minLo, lons[i]);
            maxLo = Math.max(maxLo, lons[i]);
        }
        this.minLat = minLa;
        this.maxLat = maxLa;
        this.minLon = minLo;
        this.maxLon = maxLo;
    }

    /** Ray casting: count how many edges a ray going east from the point crosses. */
    public boolean contains(double lat, double lon) {
        if (lat < minLat || lat > maxLat || lon < minLon || lon > maxLon) {
            return false;
        }
        boolean inside = false;
        for (int i = 0, j = lats.length - 1; i < lats.length; j = i++) {
            boolean crosses = (lats[i] > lat) != (lats[j] > lat);
            if (crosses && lon < (lons[j] - lons[i]) * (lat - lats[i]) / (lats[j] - lats[i]) + lons[i]) {
                inside = !inside;
            }
        }
        return inside;
    }
}
