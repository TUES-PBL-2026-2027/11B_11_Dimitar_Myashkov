package bg.veloroute.importer;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.RoutingProfile;
import bg.veloroute.core.routing.AStarPathFinder;
import bg.veloroute.core.routing.PathFinder;
import bg.veloroute.core.routing.Route;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Routes around every flight of stairs in a graph, to check after an import that:
 * <ul>
 *   <li>no route ever uses stairs (a hard rule; a violation is a bug), and</li>
 *   <li>the ways around are sensible: a very long detour, or a big area reachable only by stairs,
 *       often means a ramp or path is missing in OpenStreetMap or a tag is mapped wrongly.</li>
 * </ul>
 * A flight is a connected group of {@code highway=steps} edges. Its two ends are the two nodes,
 * among those where it meets other ways, that are farthest apart (usually the top and the bottom).
 */
final class StairsCheck {

    /** Detours longer than this (beyond the length of the stairs themselves) are flagged. */
    static final double FLAG_DETOUR_M = 1000;
    /** Areas reachable only by stairs are flagged when they have at least this much rideable way. */
    static final double FLAG_ISLAND_M = 500;

    /** One flight of stairs between two ends that also touch other ways. */
    record Flight(Node a, Node b, double stairsM) {
    }

    enum Outcome {
        /** A way around was found. */
        DETOUR,
        /** The two ends are in separate areas: the stairs are the only link (e.g. an underpass). */
        ONLY_LINK,
        /** An end touches no way this profile may ride (e.g. only footways in strict mode). */
        END_NOT_RIDEABLE,
        /** Both ends are in the same area but no route was found (e.g. one-way streets). */
        NO_ROUTE
    }

    /**
     * How one profile got around one flight.
     *
     * @param routeM  length of the way around, for {@link Outcome#DETOUR}
     * @param islandM rideable length of the smaller area, for {@link Outcome#ONLY_LINK}
     */
    record Result(Flight flight, String profile, Outcome outcome, double routeM, double islandM, long stairsUsed) {

        double detourM() {
            return outcome == Outcome.DETOUR ? routeM - flight.stairsM() : Double.NaN;
        }

        boolean flagged() {
            return switch (outcome) {
                case DETOUR -> detourM() > FLAG_DETOUR_M;
                case ONLY_LINK -> islandM >= FLAG_ISLAND_M;
                case NO_ROUTE -> true;
                case END_NOT_RIDEABLE -> false;
            };
        }

        /** Sort key for the report: the most suspicious first. */
        double severity() {
            return switch (outcome) {
                case NO_ROUTE -> Double.MAX_VALUE;
                case ONLY_LINK -> islandM * 2;
                case DETOUR -> detourM();
                case END_NOT_RIDEABLE -> 0;
            };
        }
    }

    /** All results, plus how many flights were dead ends (only one end touches other ways). */
    record Report(List<Result> results, int deadEnds) {

        long stairsUsed() {
            return results.stream().filter(r -> r.stairsUsed() > 0).count();
        }

        List<Result> flagged() {
            return results.stream().filter(Result::flagged)
                    .sorted(Comparator.comparingDouble(Result::severity).reversed()).toList();
        }

        List<Result> of(String profile, Outcome outcome) {
            return results.stream().filter(r -> r.profile().equals(profile) && r.outcome() == outcome).toList();
        }
    }

    private StairsCheck() {
    }

    static Report run(Graph graph, List<? extends RoutingProfile> profiles) {
        Flights flights = findFlights(graph);
        PathFinder pathFinder = new AStarPathFinder();
        List<Result> results = new ArrayList<>();
        for (RoutingProfile profile : profiles) {
            Areas areas = Areas.of(graph, profile);
            results.addAll(flights.flights().parallelStream()
                    .map(flight -> check(graph, pathFinder, profile, areas, flight))
                    .toList());
        }
        return new Report(results, flights.deadEnds());
    }

    private static Result check(Graph graph, PathFinder pathFinder, RoutingProfile profile, Areas areas,
                                Flight flight) {
        String name = profile.toString();
        Integer areaA = areas.areaOf(flight.a());
        Integer areaB = areas.areaOf(flight.b());
        if (areaA == null || areaB == null) {
            return new Result(flight, name, Outcome.END_NOT_RIDEABLE, 0, 0, 0);
        }
        if (!areaA.equals(areaB)) {
            double island = Math.min(areas.lengthM(areaA), areas.lengthM(areaB));
            return new Result(flight, name, Outcome.ONLY_LINK, 0, island, 0);
        }
        Optional<Route> route = pathFinder.findPath(graph, flight.a(), flight.b(), profile);
        return route.map(r -> new Result(flight, name, Outcome.DETOUR, r.distanceM(), 0, stairsIn(r)))
                .orElseGet(() -> new Result(flight, name, Outcome.NO_ROUTE, 0, 0, 0));
    }

    /**
     * The connected areas a profile can ride in, ignoring direction: union-find over the edges the
     * profile may use, with the total length of way in each area.
     */
    private static final class Areas {
        private final Map<Long, Integer> indexOf = new HashMap<>();
        private int[] parent;
        private double[] lengthM;

        static Areas of(Graph graph, RoutingProfile profile) {
            Areas areas = new Areas();
            List<Edge> rideable = graph.edges().filter(profile::isTraversable).toList();
            for (Edge edge : rideable) {
                areas.indexOf.putIfAbsent(edge.from().id(), areas.indexOf.size());
                areas.indexOf.putIfAbsent(edge.to().id(), areas.indexOf.size());
            }
            int n = areas.indexOf.size();
            areas.parent = new int[n];
            for (int i = 0; i < n; i++) {
                areas.parent[i] = i;
            }
            for (Edge edge : rideable) {
                areas.union(areas.indexOf.get(edge.from().id()), areas.indexOf.get(edge.to().id()));
            }
            // Count each way once, whether it is one-way or two-way.
            areas.lengthM = new double[n];
            Set<Edge> counted = new HashSet<>();
            for (Edge edge : rideable) {
                if (!counted.contains(edge.reversed()) && counted.add(edge)) {
                    areas.lengthM[areas.find(areas.indexOf.get(edge.from().id()))] += edge.lengthM();
                }
            }
            return areas;
        }

        /** The area a node is in, or {@code null} if the profile may ride no way at the node. */
        Integer areaOf(Node node) {
            Integer index = indexOf.get(node.id());
            return index == null ? null : find(index);
        }

        double lengthM(int area) {
            return lengthM[area];
        }

        private int find(int i) {
            while (parent[i] != i) {
                parent[i] = parent[parent[i]];
                i = parent[i];
            }
            return i;
        }

        private void union(int a, int b) {
            parent[find(a)] = find(b);
        }
    }

    record Flights(List<Flight> flights, int deadEnds) {
    }

    static Flights findFlights(Graph graph) {
        // Stairs edges as an undirected graph; other ways only matter as "this node touches a way".
        Map<Long, List<Edge>> stairs = new HashMap<>();
        Set<Long> touchesOtherWays = new HashSet<>();
        graph.edges().forEach(edge -> {
            if (edge.wayType() == WayType.STEPS) {
                stairs.computeIfAbsent(edge.from().id(), k -> new ArrayList<>()).add(edge);
                stairs.computeIfAbsent(edge.to().id(), k -> new ArrayList<>()).add(edge.reversed());
            } else {
                touchesOtherWays.add(edge.from().id());
                touchesOtherWays.add(edge.to().id());
            }
        });

        List<Flight> flights = new ArrayList<>();
        int deadEnds = 0;
        Set<Long> seen = new HashSet<>();
        for (Long start : stairs.keySet().stream().sorted().toList()) {
            if (!seen.add(start)) {
                continue;
            }
            List<Node> ends = new ArrayList<>();
            double lengthM = 0;
            Set<Edge> counted = new HashSet<>();
            Deque<Long> todo = new ArrayDeque<>(List.of(start));
            while (!todo.isEmpty()) {
                long id = todo.pop();
                List<Edge> edges = stairs.get(id);
                if (touchesOtherWays.contains(id)) {
                    ends.add(edges.getFirst().from());
                }
                for (Edge edge : edges) {
                    if (!counted.contains(edge.reversed()) && counted.add(edge)) {
                        lengthM += edge.lengthM();
                    }
                    if (seen.add(edge.to().id())) {
                        todo.push(edge.to().id());
                    }
                }
            }
            if (ends.size() < 2) {
                deadEnds++;
                continue;
            }
            flights.add(farthestApart(ends, lengthM));
        }
        return new Flights(flights, deadEnds);
    }

    private static Flight farthestApart(List<Node> ends, double lengthM) {
        Node bestA = ends.get(0);
        Node bestB = ends.get(1);
        double best = -1;
        for (int i = 0; i < ends.size(); i++) {
            for (int j = i + 1; j < ends.size(); j++) {
                double d = ends.get(i).distanceM(ends.get(j));
                if (d > best) {
                    best = d;
                    bestA = ends.get(i);
                    bestB = ends.get(j);
                }
            }
        }
        // For a simple flight the stairs' length is the distance to cover; for a branching group
        // the straight line between the chosen ends is a fairer baseline than the sum of branches.
        return new Flight(bestA, bestB, ends.size() == 2 ? lengthM : best);
    }

    private static long stairsIn(Route route) {
        return route.edges().stream().filter(e -> e.wayType() == WayType.STEPS).count();
    }

    /** Flagged flights as GeoJSON lines from end to end, for viewing on geojson.io. */
    static String flaggedGeoJson(Report report) {
        StringBuilder json = new StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[");
        List<Result> flagged = report.flagged();
        for (int i = 0; i < flagged.size(); i++) {
            Result r = flagged.get(i);
            Flight f = r.flight();
            if (i > 0) {
                json.append(',');
            }
            String colour = switch (r.outcome()) {
                case NO_ROUTE -> "#c0392b";
                case ONLY_LINK -> "#8e44ad";
                default -> "#e67e22";
            };
            json.append(String.format(Locale.ROOT,
                    "{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":"
                            + "[[%.6f,%.6f],[%.6f,%.6f]]},\"properties\":{\"profile\":\"%s\",\"outcome\":\"%s\","
                            + "\"stairsM\":%.0f,\"detourM\":%s,\"islandM\":%s,\"stroke\":\"%s\",\"stroke-width\":6}}",
                    f.a().lon(), f.a().lat(), f.b().lon(), f.b().lat(), r.profile(), r.outcome(), f.stairsM(),
                    r.outcome() == Outcome.DETOUR ? String.format(Locale.ROOT, "%.0f", r.detourM()) : "null",
                    r.outcome() == Outcome.ONLY_LINK ? String.format(Locale.ROOT, "%.0f", r.islandM()) : "null",
                    colour));
        }
        return json.append("]}").toString();
    }
}
