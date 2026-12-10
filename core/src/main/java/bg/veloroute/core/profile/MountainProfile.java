package bg.veloroute.core.profile;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;

/** Mountain bike: happy on gravel, dirt, tracks and paths; climbs more easily. */
public final class MountainProfile extends BikeProfile {

    public MountainProfile() {
        this(true);
    }

    public MountainProfile(boolean allowPushing) {
        super(allowPushing);
    }

    @Override
    public String name() {
        return "mountain";
    }

    @Override
    protected double surfaceFactor(Surface surface) {
        return switch (surface) {
            case PAVED, GRAVEL, UNKNOWN -> 1.0;
            case DIRT -> 1.05;
            case SETT -> 1.15;
            case SAND -> 1.6;
        };
    }

    @Override
    protected double infrastructureFactor(Edge edge) {
        boolean trail = edge.wayType() == WayType.TRACK || edge.wayType() == WayType.PATH;
        if (trail && !requiresPushing(edge)) {
            return Math.min(BIKE_PATH_FACTOR, super.infrastructureFactor(edge));
        }
        return super.infrastructureFactor(edge);
    }

    @Override
    protected double gradePenaltyPerPercent() {
        return 0.10;
    }
}
