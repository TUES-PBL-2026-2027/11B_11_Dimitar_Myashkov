package bg.veloroute.importer.dem;

/** Elevation of any point; the importer samples it at every graph node. */
public interface ElevationModel {

    /** Elevation in metres at the given point, or {@code NaN} if the point is outside the model or has no data. */
    double elevationAt(double lat, double lon);
}
