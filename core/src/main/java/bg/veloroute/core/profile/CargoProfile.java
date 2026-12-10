package bg.veloroute.core.profile;

import bg.veloroute.core.graph.Barrier;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Surface;
import bg.veloroute.core.graph.WayType;

/**
 * Cargo bike or bike with a trailer: cannot pass kerbs, cycle barriers or sand; avoids
 * cobblestones, narrow paths and steep climbs.
 */
public final class CargoProfile extends BikeProfile {

    /** Extra factor for narrow paths and tracks, where a wide bike barely fits. */
    public static final double NARROW_WAY_FACTOR = 1.5;

    public CargoProfile() {
        this(true);
    }

    public CargoProfile(boolean allowPushing) {
        super(allowPushing);
    }

    @Override
    public String name() {
        return "cargo";
    }

    @Override
    protected boolean allows(Edge edge) {
        return edge.barrier() == Barrier.NONE && edge.surface() != Surface.SAND;
    }

    @Override
    protected double surfaceFactor(Surface surface) {
        return switch (surface) {
            case PAVED -> 1.0;
            case UNKNOWN -> 1.2;
            case SETT, GRAVEL -> 2.0;
            case DIRT -> 2.5;
            case SAND -> 5.0; // not traversable anyway, see allows()
        };
    }

    @Override
    protected double infrastructureFactor(Edge edge) {
        double factor = super.infrastructureFactor(edge);
        boolean narrow = edge.wayType() == WayType.PATH || edge.wayType() == WayType.TRACK;
        return narrow ? factor * NARROW_WAY_FACTOR : factor;
    }

    @Override
    protected double gradePenaltyPerPercent() {
        return 0.30;
    }
}
