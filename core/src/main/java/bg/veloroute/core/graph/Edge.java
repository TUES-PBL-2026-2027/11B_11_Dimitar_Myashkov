package bg.veloroute.core.graph;

import java.util.Objects;

/**
 * A directed segment of the road graph. A two-way street is stored as two edges, one in each
 * direction (see {@link #reversed()}).
 *
 * @param from       start node
 * @param to         end node
 * @param lengthM    length in metres; must be at least the straight-line distance between the
 *                   ends, or the A* heuristic stops being admissible
 * @param wayType    kind of way
 * @param surface    surface
 * @param bikeAccess whether bicycles are allowed
 * @param bikeLane   the road has a bike lane or track ({@code cycleway=lane / track})
 * @param inPark     the way is inside a park ({@code leisure=park})
 * @param barrier    barrier on the edge, if any
 * @param grade      grade in percent in the direction of travel; positive means uphill
 */
public record Edge(Node from,
                   Node to,
                   double lengthM,
                   WayType wayType,
                   Surface surface,
                   BikeAccess bikeAccess,
                   boolean bikeLane,
                   boolean inPark,
                   Barrier barrier,
                   double grade) {

    public Edge {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(wayType, "wayType");
        Objects.requireNonNull(surface, "surface");
        Objects.requireNonNull(bikeAccess, "bikeAccess");
        Objects.requireNonNull(barrier, "barrier");
        if (!Double.isFinite(lengthM) || lengthM < 0) {
            throw new IllegalArgumentException("Invalid length " + lengthM);
        }
        if (!Double.isFinite(grade)) {
            throw new IllegalArgumentException("Invalid grade " + grade);
        }
    }

    /** The same segment travelled the other way: ends swapped, grade negated. */
    public Edge reversed() {
        return new Edge(to, from, lengthM, wayType, surface, bikeAccess, bikeLane, inPark, barrier, -grade);
    }

    /** Whether the edge counts as bike infrastructure (bike lane or park) for statistics. */
    public boolean isBikeInfrastructure() {
        return wayType == WayType.CYCLEWAY || bikeAccess == BikeAccess.DESIGNATED || bikeLane || inPark;
    }

    /** Starts building an edge between two nodes. Length and grade default to values computed from the nodes. */
    public static Builder between(Node from, Node to) {
        return new Builder(from, to);
    }

    /** Builder with sensible defaults: a paved residential street with no bike tags. */
    public static final class Builder {
        private final Node from;
        private final Node to;
        private Double lengthM;
        private Double grade;
        private WayType wayType = WayType.RESIDENTIAL;
        private Surface surface = Surface.PAVED;
        private BikeAccess bikeAccess = BikeAccess.UNKNOWN;
        private boolean bikeLane;
        private boolean inPark;
        private Barrier barrier = Barrier.NONE;

        private Builder(Node from, Node to) {
            this.from = Objects.requireNonNull(from, "from");
            this.to = Objects.requireNonNull(to, "to");
        }

        public Builder lengthM(double lengthM) {
            this.lengthM = lengthM;
            return this;
        }

        public Builder grade(double grade) {
            this.grade = grade;
            return this;
        }

        public Builder wayType(WayType wayType) {
            this.wayType = wayType;
            return this;
        }

        public Builder surface(Surface surface) {
            this.surface = surface;
            return this;
        }

        public Builder bikeAccess(BikeAccess bikeAccess) {
            this.bikeAccess = bikeAccess;
            return this;
        }

        public Builder bikeLane(boolean bikeLane) {
            this.bikeLane = bikeLane;
            return this;
        }

        public Builder inPark(boolean inPark) {
            this.inPark = inPark;
            return this;
        }

        public Builder barrier(Barrier barrier) {
            this.barrier = barrier;
            return this;
        }

        public Edge build() {
            double length = lengthM != null ? lengthM : from.distanceM(to);
            double g = grade != null ? grade : gradeFromElevation(length);
            return new Edge(from, to, length, wayType, surface, bikeAccess, bikeLane, inPark, barrier, g);
        }

        private double gradeFromElevation(double length) {
            if (length == 0 || !from.hasElevation() || !to.hasElevation()) {
                return 0;
            }
            return (to.elevation() - from.elevation()) / length * 100.0;
        }
    }
}
