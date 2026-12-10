package bg.veloroute.core.routing;

import bg.veloroute.core.geo.Geo;
import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Plans trips of a chosen length, for riders who want to ride further than the shortest way:
 * <ul>
 *   <li>{@link #aToB}: from A to B, but about {@code targetM} long;</li>
 *   <li>{@link #roundTrip}: from home to a stop (a shop) and back, about {@code targetM} in total;</li>
 *   <li>{@link #loop}: from home and back, about {@code targetM}, with no stop.</li>
 * </ul>
 *
 * <p>The extra length comes from via points: on an ellipse around A and B (or home and the stop),
 * or on a triangle from home for a loop, tried in {@value #DIRECTIONS} directions. Each leg is
 * routed with every node of the earlier legs forbidden, so <b>a trip never uses the same street or
 * junction twice</b> and never goes round in circles. The only exception is unavoidable: if home
 * or the stop is at the end of a dead-end street, that dead-end stretch is ridden in and out.
 *
 * <p>Via points start where the straight-line distance would give the wanted length divided by
 * {@link #ROAD_FACTOR}; each direction is then rescaled up to {@value #PASSES} times from the
 * length it actually produced. Candidates are scored on length, hilliness and how bike-friendly
 * they are, and up to {@value #MAX_ALTERNATIVES} clearly different ones are returned, best first.
 */
public final class TripPlanner {

    /** A trip within this share of the wanted length counts as a match. */
    public static final double LENGTH_TOLERANCE = 0.10;
    public static final int MAX_ALTERNATIVES = 3;

    /** Typical road distance divided by straight-line distance; the first guess for via points. */
    static final double ROAD_FACTOR = 1.3;
    static final int DIRECTIONS = 12;
    static final int PASSES = 3;
    /** An alternative may share at most this share of its length with a better one. */
    static final double MAX_SHARED = 0.5;
    // Score = LENGTH_WEIGHT × (|error| − LENGTH_SLACK) / tolerance
    //       + HILL_WEIGHT × (m/km outside the wanted hilliness band) + cost per metre.
    /** Length errors up to this share do not count: 9.8 km and 10 km are equally good. */
    static final double LENGTH_SLACK = 0.02;
    static final double LENGTH_WEIGHT = 3;
    /** Each m/km outside the band weighs as much as 5 % of length error. */
    static final double HILL_WEIGHT = 1.5;

    private final Graph graph;
    private final Router router;
    private final PathFinder pathFinder = new AStarPathFinder();

    public TripPlanner(Graph graph) {
        this(graph, new Router(graph));
    }

    /** Shares the router (and its cached networks) with other users of the graph. */
    public TripPlanner(Graph graph, Router router) {
        this.graph = Objects.requireNonNull(graph, "graph");
        this.router = Objects.requireNonNull(router, "router");
    }

    /** From A to B, about {@code targetM} long. Never shorter than the shortest route. */
    public List<Trip> aToB(double fromLat, double fromLon, double toLat, double toLon,
                           double targetM, Hilliness hilliness, RoutingProfile profile) {
        requirePositive(targetM);
        Optional<Node> a = router.snap(fromLat, fromLon, profile);
        Optional<Node> b = router.snap(toLat, toLon, profile);
        if (a.isEmpty() || b.isEmpty()) {
            return List.of();
        }
        Ends ends = new Ends(a.get(), List.of(), List.of(), b.get(), List.of(), List.of(), null, List.of(), List.of());
        double gap = a.get().distanceM(b.get());
        List<Function<Double, List<double[]>>> shapes = new ArrayList<>();
        shapes.add(scale -> List.of()); // the plain route, for targets close to the shortest
        for (int k = 0; k < DIRECTIONS; k++) {
            double angle = 2 * Math.PI * k / DIRECTIONS;
            shapes.add(scale -> ellipsePoint(a.get(), b.get(), gap, targetM / ROAD_FACTOR * scale, angle)
                    .map(List::of).orElse(List.of()));
        }
        return plan(ends, shapes, targetM, hilliness, profile);
    }

    /** From home to a stop and back, about {@code targetM} in total; the way back is a different way. */
    public List<Trip> roundTrip(double homeLat, double homeLon, double stopLat, double stopLon,
                                double targetM, Hilliness hilliness, RoutingProfile profile) {
        requirePositive(targetM);
        Optional<Node> home = router.snap(homeLat, homeLon, profile);
        Optional<Node> stop = router.snap(stopLat, stopLon, profile);
        if (home.isEmpty() || stop.isEmpty() || home.get().id() == stop.get().id()) {
            return List.of();
        }
        Optional<Stem> homeStem = Stem.of(graph, home.get(), profile);
        Optional<Stem> stopStem = Stem.of(graph, stop.get(), profile);
        if (homeStem.isEmpty() || stopStem.isEmpty()) {
            return List.of();
        }
        Ends ends = new Ends(home.get(), homeStem.get().out(), homeStem.get().back(),
                home.get(), homeStem.get().out(), homeStem.get().back(),
                stop.get(), stopStem.get().out(), stopStem.get().back());
        Node h = homeStem.get().junction(home.get());
        Node s = stopStem.get().junction(stop.get());
        double gap = h.distanceM(s);
        List<Function<Double, List<double[]>>> shapes = new ArrayList<>();
        shapes.add(scale -> List.of(STOP)); // there and back by different ways
        for (int k = 0; k < DIRECTIONS; k++) {
            double angle = 2 * Math.PI * k / DIRECTIONS;
            Function<Double, Optional<double[]>> via =
                    scale -> ellipsePoint(h, s, gap, targetM / ROAD_FACTOR * scale - gap, angle);
            // The extra length on the way there, or on the way back.
            shapes.add(scale -> via.apply(scale).map(p -> List.of(p, STOP)).orElse(List.of(STOP)));
            shapes.add(scale -> via.apply(scale).map(p -> List.of(STOP, p)).orElse(List.of(STOP)));
        }
        return plan(ends, shapes, targetM, hilliness, profile);
    }

    /** From home and back to it, about {@code targetM}, without a stop. */
    public List<Trip> loop(double homeLat, double homeLon, double targetM, Hilliness hilliness,
                           RoutingProfile profile) {
        requirePositive(targetM);
        Optional<Node> home = router.snap(homeLat, homeLon, profile);
        if (home.isEmpty()) {
            return List.of();
        }
        Optional<Stem> stem = Stem.of(graph, home.get(), profile);
        if (stem.isEmpty()) {
            return List.of();
        }
        Ends ends = new Ends(home.get(), stem.get().out(), stem.get().back(),
                home.get(), stem.get().out(), stem.get().back(), null, List.of(), List.of());
        Node h = stem.get().junction(home.get());
        List<Function<Double, List<double[]>>> shapes = new ArrayList<>();
        for (int k = 0; k < DIRECTIONS; k++) {
            double heading = 2 * Math.PI * k / DIRECTIONS;
            // An equilateral triangle from home: two sides of r and the side between them, also r.
            shapes.add(scale -> {
                double r = targetM / ROAD_FACTOR * scale / 3;
                return List.of(towards(h, r, heading - Math.PI / 6), towards(h, r, heading + Math.PI / 6));
            });
        }
        return plan(ends, shapes, targetM, hilliness, profile);
    }

    // ---------------------------------------------------------------------------------------------

    /** Marks where the stop goes in a list of via points. */
    private static final double[] STOP = new double[0];

    /**
     * Where a trip starts and ends, and its optional stop, each with the dead-end stretch that
     * leads from it to the rest of the network (empty if there is none).
     */
    private record Ends(Node start, List<Edge> startOut, List<Edge> startBack,
                        Node end, List<Edge> endOut, List<Edge> endBack,
                        Node stop, List<Edge> stopOut, List<Edge> stopBack) {

        boolean closed() {
            return start.id() == end.id();
        }
    }

    /** A planned candidate and its score; lower is better. */
    private record Candidate(Trip trip, double score, int shape, double scale) {
    }

    private List<Trip> plan(Ends ends, List<Function<Double, List<double[]>>> shapes, double targetM,
                            Hilliness hilliness, RoutingProfile profile) {
        Map<Integer, Double> scales = new HashMap<>();
        IntStream.range(0, shapes.size()).forEach(i -> scales.put(i, 1.0));
        List<Candidate> all = new ArrayList<>();

        for (int pass = 0; pass < PASSES && !scales.isEmpty(); pass++) {
            Map<Integer, Double> current = Map.copyOf(scales);
            List<Candidate> found = current.entrySet().parallelStream()
                    .map(e -> build(ends, shapes.get(e.getKey()).apply(e.getValue()), targetM, hilliness, profile)
                            .map(trip -> new Candidate(trip, score(trip, hilliness, profile), e.getKey(), e.getValue())))
                    .flatMap(Optional::stream)
                    .toList();
            all.addAll(found);
            scales.clear();
            for (Candidate c : found) {
                if (!c.trip().withinTolerance() && !c.trip().viaPoints().isEmpty()) {
                    double next = c.scale() / (1 + c.trip().lengthError());
                    scales.put(c.shape(), Math.max(0.3, Math.min(3.0, next)));
                }
            }
        }
        return choose(all);
    }

    /** Routes one candidate: the legs between start, via points, stop and end, with stems added. */
    private Optional<Trip> build(Ends ends, List<double[]> waypoints, double targetM, Hilliness hilliness,
                                 RoutingProfile profile) {
        Node first = junction(ends.start(), ends.startOut());
        Node last = junction(ends.end(), ends.endOut());

        // The dead-end stretches belong to the start, stop and end; no leg may enter them.
        Set<Long> used = new HashSet<>();
        used.addAll(nodesOf(ends.start(), ends.startOut()));
        used.addAll(nodesOf(ends.end(), ends.endOut()));
        if (ends.stop() != null) {
            used.addAll(nodesOf(ends.stop(), ends.stopOut()));
        }
        Node stopJunction = ends.stop() == null ? null : junction(ends.stop(), ends.stopOut());
        used.remove(first.id());
        used.remove(last.id());
        if (stopJunction != null) {
            used.remove(stopJunction.id());
        }
        Set<Long> stems = Set.copyOf(used);

        // The fixed and via points in order.
        List<Node> points = new ArrayList<>();
        List<Node> vias = new ArrayList<>();
        points.add(first);
        boolean stopAdded = false;
        for (double[] p : waypoints) {
            if (p == STOP) {
                points.add(stopJunction);
                stopAdded = true;
                continue;
            }
            Optional<Node> via = snapVia(p, profile, stems);
            if (via.isEmpty()) {
                return Optional.empty();
            }
            points.add(via.get());
            vias.add(via.get());
        }
        if (ends.stop() != null && !stopAdded) {
            return Optional.empty();
        }
        points.add(last);
        if (points.size() < 2 || new HashSet<>(points.stream().map(Node::id).toList()).size()
                < points.size() - (ends.closed() ? 1 : 0)) {
            return Optional.empty(); // two points snapped to the same node
        }

        List<Edge> edges = new ArrayList<>(ends.startOut());
        used.add(first.id());
        for (int i = 0; i + 1 < points.size(); i++) {
            Node from = points.get(i);
            Node to = points.get(i + 1);
            Set<Long> forbidden = new HashSet<>(used);
            forbidden.remove(from.id());
            forbidden.remove(to.id()); // the end of a loop is its start
            Optional<Route> leg = pathFinder.findPath(graph, from, to, new NodeExcludingProfile(profile, forbidden));
            if (leg.isEmpty()) {
                return Optional.empty();
            }
            for (Edge edge : leg.get().edges()) {
                if (!used.add(edge.to().id()) && !(edge.to().id() == last.id() && i + 2 == points.size())) {
                    return Optional.empty(); // the leg crossed itself
                }
            }
            edges.addAll(leg.get().edges());
            if (stopJunction != null && to.id() == stopJunction.id()) {
                edges.addAll(ends.stopBack()); // into the stop's dead end
                edges.addAll(ends.stopOut());  // and out again
            }
        }
        edges.addAll(ends.endBack());

        Route route = new Route(ends.start(), edges);
        if (!circleFree(route, stems, ends)) {
            return Optional.empty();
        }
        return Optional.of(new Trip(route, vias, targetM));
    }

    /** Every node at most once, except the dead-end stretches (in and out) and a loop's home. */
    private static boolean circleFree(Route route, Set<Long> stems, Ends ends) {
        Map<Long, Integer> visits = new HashMap<>();
        for (Node node : route.nodes()) {
            visits.merge(node.id(), 1, Integer::sum);
        }
        for (Map.Entry<Long, Integer> entry : visits.entrySet()) {
            long id = entry.getKey();
            boolean twiceAllowed = stems.contains(id)
                    || (ends.closed() && id == ends.start().id())
                    || (ends.stop() != null && id == ends.stop().id())
                    || isJunctionOfStem(id, ends);
            if (entry.getValue() > (twiceAllowed ? 2 : 1)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isJunctionOfStem(long id, Ends ends) {
        return (!ends.startOut().isEmpty() && ends.closed() && junction(ends.start(), ends.startOut()).id() == id)
                || (ends.stop() != null && !ends.stopOut().isEmpty()
                && junction(ends.stop(), ends.stopOut()).id() == id);
    }

    private List<Trip> choose(List<Candidate> candidates) {
        List<Candidate> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparing((Candidate c) -> !c.trip().withinTolerance())
                .thenComparingDouble(Candidate::score));
        List<Trip> chosen = new ArrayList<>();
        List<Set<String>> chosenEdges = new ArrayList<>();
        for (Candidate c : sorted) {
            if (chosen.size() == MAX_ALTERNATIVES) {
                break;
            }
            Set<String> edges = wayKeys(c.trip().route());
            boolean distinct = chosenEdges.stream()
                    .noneMatch(other -> sharedLengthShare(c.trip().route(), other) > MAX_SHARED);
            if (distinct) {
                chosen.add(c.trip());
                chosenEdges.add(edges);
            }
        }
        return chosen;
    }

    private static double score(Trip trip, Hilliness hilliness, RoutingProfile profile) {
        double cost = trip.route().edges().stream().mapToDouble(profile::edgeCost).sum();
        double costPerMetre = trip.lengthM() == 0 ? 0 : cost / trip.lengthM();
        return LENGTH_WEIGHT * Math.max(0, Math.abs(trip.lengthError()) - LENGTH_SLACK) / LENGTH_TOLERANCE
                + HILL_WEIGHT * hilliness.distanceOutside(trip.climbPerKm())
                + costPerMetre;
    }

    /** Edges as direction-free keys, to compare alternatives. */
    private static Set<String> wayKeys(Route route) {
        Set<String> keys = new HashSet<>();
        for (Edge e : route.edges()) {
            keys.add(Math.min(e.from().id(), e.to().id()) + "-" + Math.max(e.from().id(), e.to().id()));
        }
        return keys;
    }

    private static double sharedLengthShare(Route route, Set<String> other) {
        double shared = 0;
        for (Edge e : route.edges()) {
            if (other.contains(Math.min(e.from().id(), e.to().id()) + "-" + Math.max(e.from().id(), e.to().id()))) {
                shared += e.lengthM();
            }
        }
        return route.distanceM() == 0 ? 1 : shared / route.distanceM();
    }

    /** A via point: the nearest node of the main network the bike can ride from, not on a stem. */
    private Optional<Node> snapVia(double[] point, RoutingProfile profile, Set<Long> stems) {
        RideableAreas areas = router.areas(profile);
        RoutingProfile plain = profile.withoutObstacles();
        return graph.nearestNode(point[0], point[1], node -> areas.inLargest(node)
                && !stems.contains(node.id())
                && graph.neighbours(node).stream().anyMatch(e -> plain.isTraversable(e) && !plain.isPushing(e)));
    }

    /**
     * A point on the ellipse with foci {@code a} and {@code b} whose distances to the foci add up to
     * {@code sumM}; {@code angle} goes round the ellipse. Empty if the ellipse would be too thin.
     */
    static Optional<double[]> ellipsePoint(Node a, Node b, double gapM, double sumM, double angle) {
        double semiMajor = sumM / 2;
        double halfGap = gapM / 2;
        if (semiMajor <= halfGap * 1.05 || semiMajor <= 0) {
            return Optional.empty();
        }
        double semiMinor = Math.sqrt(semiMajor * semiMajor - halfGap * halfGap);
        double midLat = (a.lat() + b.lat()) / 2;
        double midLon = (a.lon() + b.lon()) / 2;
        // Unit vector from a to b in metres (east, north); for a == b, any direction.
        double east = (b.lon() - a.lon()) * Geo.METRES_PER_DEGREE * Math.cos(Math.toRadians(midLat));
        double north = (b.lat() - a.lat()) * Geo.METRES_PER_DEGREE;
        double length = Math.hypot(east, north);
        double ux = length == 0 ? 1 : east / length;
        double uy = length == 0 ? 0 : north / length;
        double x = semiMajor * Math.cos(angle) * ux - semiMinor * Math.sin(angle) * uy;
        double y = semiMajor * Math.cos(angle) * uy + semiMinor * Math.sin(angle) * ux;
        return Optional.of(Geo.offset(midLat, midLon, y, x));
    }

    private static double[] towards(Node from, double distanceM, double heading) {
        return Geo.offset(from.lat(), from.lon(), distanceM * Math.cos(heading), distanceM * Math.sin(heading));
    }

    private static Node junction(Node point, List<Edge> out) {
        return out.isEmpty() ? point : out.getLast().to();
    }

    private static Collection<Long> nodesOf(Node point, List<Edge> out) {
        Set<Long> nodes = new LinkedHashSet<>();
        nodes.add(point.id());
        for (Edge e : out) {
            nodes.add(e.to().id());
        }
        return nodes;
    }

    private static void requirePositive(double targetM) {
        if (!(targetM > 0)) {
            throw new IllegalArgumentException("Target length must be positive: " + targetM);
        }
    }

    /**
     * The dead-end stretch from a point to the first real junction, if the point is on a dead-end
     * street: {@code out} leads from the point to the junction, {@code back} from the junction to
     * the point, both in riding order. Both are empty if the point is not on a dead end. Empty if the stretch cannot be
     * ridden back.
     */
    record Stem(List<Edge> out, List<Edge> back) {

        Node junction(Node point) {
            return TripPlanner.junction(point, out);
        }

        static Optional<Stem> of(Graph graph, Node point, RoutingProfile profile) {
            List<Node> neighbours = neighbours(graph, point, profile);
            // On a one-way way the point is reached from behind and left ahead: not a dead end.
            boolean oneWay = graph.neighbours(point).stream()
                    .anyMatch(e -> profile.isTraversable(e) && !isTwoWay(graph, e, profile));
            if (neighbours.size() >= 3 || oneWay) {
                return Optional.of(new Stem(List.of(), List.of()));
            }
            List<List<Edge>> toJunction = new ArrayList<>();
            int deadEnds = 0;
            for (Edge first : graph.neighbours(point)) {
                if (!profile.isTraversable(first)) {
                    continue;
                }
                Optional<List<Edge>> walk = walkToJunction(graph, point, first, profile);
                if (walk.isPresent()) {
                    toJunction.add(walk.get());
                } else {
                    deadEnds++;
                }
            }
            boolean onDeadEnd = neighbours.size() == 1 || (neighbours.size() == 2 && deadEnds > 0);
            if (!onDeadEnd || toJunction.isEmpty()) {
                return Optional.of(new Stem(List.of(), List.of()));
            }
            List<Edge> out = toJunction.getFirst();
            List<Edge> back = new ArrayList<>();
            for (Edge e : out.reversed()) {
                Optional<Edge> reverse = graph.neighbours(e.to()).stream()
                        .filter(r -> r.to().id() == e.from().id() && profile.isTraversable(r))
                        .findFirst();
                if (reverse.isEmpty()) {
                    return Optional.empty();
                }
                back.add(reverse.get());
            }
            return Optional.of(new Stem(out, back));
        }

        /** Follows a chain of nodes with one way on; empty if it ends in a dead end. */
        private static Optional<List<Edge>> walkToJunction(Graph graph, Node start, Edge first, RoutingProfile profile) {
            List<Edge> path = new ArrayList<>(List.of(first));
            Set<Long> seen = new HashSet<>(List.of(start.id()));
            Node previous = start;
            Node current = first.to();
            while (seen.add(current.id())) {
                List<Node> next = neighbours(graph, current, profile);
                long previousId = previous.id();
                List<Edge> onward = graph.neighbours(current).stream()
                        .filter(e -> profile.isTraversable(e) && e.to().id() != previousId)
                        .toList();
                // A one-way link means other ways meet here that this node cannot see (edges
                // arriving from them are not in its list), so treat it as the junction.
                if (next.size() >= 3 || onward.stream().anyMatch(e -> !isTwoWay(graph, e, profile))) {
                    return Optional.of(path);
                }
                if (onward.isEmpty()) {
                    return Optional.empty(); // dead end
                }
                path.add(onward.getFirst());
                previous = current;
                current = onward.getFirst().to();
            }
            return Optional.empty(); // a ring of nodes with no junction
        }

        private static boolean isTwoWay(Graph graph, Edge edge, RoutingProfile profile) {
            return graph.neighbours(edge.to()).stream()
                    .anyMatch(back -> back.to().id() == edge.from().id() && profile.isTraversable(back));
        }

        private static List<Node> neighbours(Graph graph, Node node, RoutingProfile profile) {
            Map<Long, Node> distinct = new HashMap<>();
            for (Edge e : graph.neighbours(node)) {
                if (profile.isTraversable(e)) {
                    distinct.putIfAbsent(e.to().id(), e.to());
                }
            }
            return new ArrayList<>(distinct.values());
        }
    }
}
