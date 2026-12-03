package bg.veloroute.core.obstacle;

import bg.veloroute.core.geo.Geo;
import bg.veloroute.core.graph.Edge;

import java.util.Objects;

/**
 * A user-reported obstacle at a point. The backend maps its database rows to this record before routing.
 *
 * @param lat    latitude, WGS 84
 * @param lon    longitude, WGS 84
 * @param type   what was reported
 * @param status review status
 */
public record Obstacle(double lat, double lon, ObstacleType type, ObstacleStatus status) {

    /** An active obstacle closes every edge that passes within this many metres of it. */
    public static final double BLOCK_RADIUS_M = 15.0;

    public Obstacle {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
    }

    public boolean isActive() {
        return status == ObstacleStatus.ACTIVE;
    }

    /** Whether this obstacle makes the edge impassable. */
    public boolean blocks(Edge edge) {
        return isActive() && Geo.pointToSegmentM(lat, lon,
                edge.from().lat(), edge.from().lon(),
                edge.to().lat(), edge.to().lon()) <= BLOCK_RADIUS_M;
    }
}
