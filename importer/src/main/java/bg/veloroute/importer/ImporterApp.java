package bg.veloroute.importer;

import bg.veloroute.core.difficulty.DifficultyCalculator;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.GraphFile;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.BikeProfile;
import bg.veloroute.core.profile.Profiles;
import bg.veloroute.core.routing.Route;
import bg.veloroute.core.routing.Hilliness;
import bg.veloroute.core.routing.Router;
import bg.veloroute.core.routing.Trip;
import bg.veloroute.core.routing.TripPlanner;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Command-line entry point.
 *
 * <pre>
 * java -jar veloroute-importer.jar build --osm bulgaria-latest.osm.pbf --dem N42E023_FABDEM_V1-2.tif --out graph.bin
 * java -jar veloroute-importer.jar route --graph graph.bin --from 42.6977,23.3219 --to 42.6680,23.3060
 * </pre>
 */
public final class ImporterApp {

    static final int OK = 0;
    static final int NO_ROUTE = 1;
    static final int USAGE = 2;
    static final int FAILED = 3;
    static final int STAIRS_USED = 4;

    private static final String USAGE_TEXT = """
            Usage:
              build --osm <file.osm.pbf> --dem <tile.tif> --out <graph.bin> [--bbox minLat,minLon,maxLat,maxLon]
                  Builds the road graph. The default area is Sofia (42.55,23.18,42.80,23.48).
              route --graph <graph.bin> --from <lat,lon> --to <lat,lon> [--profile city|mountain|cargo] [--strict]
                    [--geojson <file>] [--gpx <file>]
                  Finds a route and prints its statistics. Writes route.geojson unless --geojson says otherwise.
                  --strict forbids pushing the bike on footways.
              trip --graph <graph.bin> --from <lat,lon> [--to <lat,lon> | --stop <lat,lon>] --km <km>
                   [--hills flat|some|hilly] [--profile city|mountain|cargo] [--strict] [--out <prefix>]
                  Plans up to 3 trips of about --km kilometres that never use a street or junction twice:
                  with --to from A to B, with --stop from A to the stop and back, otherwise a loop from A.
                  Writes <prefix>-1.geojson, <prefix>-2.geojson, ... (default prefix: trip).
              check-stairs --graph <graph.bin> [--report <file.geojson>] [--top <n>]
                  Routes around every flight of stairs (city profile, with and without pushing). Fails
                  (exit code 4) if any route uses stairs; lists detours over 1 km and stairs with no
                  way around, and writes them to stairs-report.geojson unless --report says otherwise.
            """;

    private final PrintStream out;
    private final PrintStream err;

    ImporterApp(PrintStream out, PrintStream err) {
        this.out = out;
        this.err = err;
    }

    public static void main(String[] args) {
        System.exit(new ImporterApp(System.out, System.err).run(args));
    }

    int run(String[] args) {
        if (args.length == 0) {
            err.print(USAGE_TEXT);
            return USAGE;
        }
        try {
            return switch (args[0]) {
                case "build" -> build(Options.parse(args, Set.of("osm", "dem", "out", "bbox"), Set.of()));
                case "route" -> route(Options.parse(args,
                        Set.of("graph", "from", "to", "profile", "geojson", "gpx"), Set.of("strict")));
                case "trip" -> trip(Options.parse(args,
                        Set.of("graph", "from", "to", "stop", "km", "hills", "profile", "out"), Set.of("strict")));
                case "check-stairs" -> checkStairs(Options.parse(args, Set.of("graph", "report", "top"), Set.of()));
                case "help", "--help", "-h" -> {
                    out.print(USAGE_TEXT);
                    yield OK;
                }
                default -> throw new IllegalArgumentException("Unknown command '" + args[0] + "'");
            };
        } catch (IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            err.print(USAGE_TEXT);
            return USAGE;
        } catch (IOException e) {
            err.println("Failed: " + e.getMessage());
            return FAILED;
        }
    }

    private int build(Options options) throws IOException {
        Path osm = options.existingFile("osm");
        Path dem = options.existingFile("dem");
        Path output = Path.of(options.required("out"));
        BoundingBox area = options.value("bbox").map(BoundingBox::parse).orElse(BoundingBox.SOFIA);

        out.printf("Building graph for %s from %s and %s ...%n", area, osm, dem);
        ImportResult result = GraphBuilder.fromOsm(osm, dem, area);
        out.println(result.stats());
        GraphFile.write(result.graph(), output);
        out.printf("Wrote %s (%,d KB)%n", output, Files.size(output) / 1024);
        return OK;
    }

    private int route(Options options) throws IOException {
        Path graphFile = options.existingFile("graph");
        double[] from = parsePoint(options.required("from"));
        double[] to = parsePoint(options.required("to"));
        boolean strict = options.flag("strict");
        BikeProfile profile = Profiles.create(options.value("profile").orElse("city"), !strict);

        long start = System.nanoTime();
        Graph graph = GraphFile.read(graphFile);
        out.printf("Loaded %,d nodes and %,d edges in %.1f s%n",
                graph.nodeCount(), graph.edgeCount(), (System.nanoTime() - start) / 1e9);

        start = System.nanoTime();
        Router router = new Router(graph);
        router.areas(profile); // once per profile; a server does this at startup
        out.printf("Found the main network for %s in %.1f s%n", profile, (System.nanoTime() - start) / 1e9);

        start = System.nanoTime();
        Optional<Route> found = router.route(from[0], from[1], to[0], to[1], profile);
        double ms = (System.nanoTime() - start) / 1e6;
        if (found.isEmpty()) {
            out.printf("No route for profile %s%s.%n", profile,
                    strict ? " – try again without --strict to allow short pushing" : "");
            return NO_ROUTE;
        }

        Route route = found.get();
        DifficultyCalculator difficulty = new DifficultyCalculator();
        double score = difficulty.score(route);
        long stairs = route.edges().stream().filter(e -> e.wayType() == WayType.STEPS).count();
        double pushedM = 0;
        double longestPushM = 0;
        double stretchM = 0;
        for (var edge : route.edges()) {
            stretchM = profile.isPushing(edge) ? stretchM + edge.lengthM() : 0;
            pushedM += profile.isPushing(edge) ? edge.lengthM() : 0;
            longestPushM = Math.max(longestPushM, stretchM);
        }
        out.printf(Locale.ROOT, """
                        Route (%s), found in %.0f ms
                          distance         %.2f km
                          climb / descent  +%.0f m / -%.0f m
                          max grade        %.1f %%
                          bike lanes/parks %.0f %%
                          uneven surface   %.0f %%
                          difficulty       %s (score %.1f)
                          pushing          %.0f m (longest stretch %.0f m)
                          stairs           %d
                          snapped start    %.0f m from the point
                          snapped end      %.0f m from the point
                        """,
                profile, ms, route.distanceM() / 1000, route.ascentM(), route.descentM(), route.maxGrade(),
                100 * route.bikeInfraShare(), 100 * route.unevenShare(), difficulty.classify(score), score,
                pushedM, longestPushM, stairs,
                distance(route.start().lat(), route.start().lon(), from),
                distance(route.end().lat(), route.end().lon(), to));

        Path geoJson = Path.of(options.value("geojson").orElse("route.geojson"));
        Files.writeString(geoJson, route.toGeoJson(), StandardCharsets.UTF_8);
        out.println("Wrote " + geoJson + " (open it on https://geojson.io)");
        Optional<String> gpx = options.value("gpx");
        if (gpx.isPresent()) {
            Files.writeString(Path.of(gpx.get()), route.toGpx("VeloRoute " + profile), StandardCharsets.UTF_8);
            out.println("Wrote " + gpx.get());
        }
        return OK;
    }

    private int trip(Options options) throws IOException {
        Path graphFile = options.existingFile("graph");
        double[] from = parsePoint(options.required("from"));
        Optional<double[]> to = options.value("to").map(ImporterApp::parsePoint);
        Optional<double[]> stop = options.value("stop").map(ImporterApp::parsePoint);
        if (to.isPresent() && stop.isPresent()) {
            throw new IllegalArgumentException("Use either --to (A to B) or --stop (round trip), not both");
        }
        double targetM = parseKm(options.required("km")) * 1000;
        Hilliness hills = parseHills(options.value("hills").orElse("flat"));
        boolean strict = options.flag("strict");
        BikeProfile profile = Profiles.create(options.value("profile").orElse("city"), !strict);
        String prefix = options.value("out").orElse("trip");

        Graph graph = GraphFile.read(graphFile);
        Router router = new Router(graph);
        router.areas(profile);
        TripPlanner planner = new TripPlanner(graph, router);

        long start = System.nanoTime();
        String mode;
        List<Trip> trips;
        if (to.isPresent()) {
            mode = "A to B";
            trips = planner.aToB(from[0], from[1], to.get()[0], to.get()[1], targetM, hills, profile);
        } else if (stop.isPresent()) {
            mode = "round trip via the stop";
            trips = planner.roundTrip(from[0], from[1], stop.get()[0], stop.get()[1], targetM, hills, profile);
        } else {
            mode = "loop";
            trips = planner.loop(from[0], from[1], targetM, hills, profile);
        }
        double ms = (System.nanoTime() - start) / 1e6;
        if (trips.isEmpty()) {
            out.printf("No %s found for profile %s.%n", mode, profile);
            return NO_ROUTE;
        }

        out.printf(Locale.ROOT, "%s, %.1f km wanted, %s, profile %s: %d trip(s) in %.0f ms%n",
                mode, targetM / 1000, hills.name().toLowerCase(Locale.ROOT).replace('_', ' '), profile,
                trips.size(), ms);
        DifficultyCalculator difficulty = new DifficultyCalculator();
        for (int i = 0; i < trips.size(); i++) {
            Trip trip = trips.get(i);
            double score = difficulty.score(trip.route());
            Path file = Path.of(prefix + "-" + (i + 1) + ".geojson");
            Files.writeString(file, trip.route().toGeoJson(), StandardCharsets.UTF_8);
            out.printf(Locale.ROOT, "  %d. %5.2f km (%+.0f %%)  climb +%.0f m (%.0f m/km)  bike lanes/parks %.0f %%  %s  → %s%n",
                    i + 1, trip.lengthM() / 1000, 100 * trip.lengthError(), trip.route().ascentM(), trip.climbPerKm(),
                    100 * trip.route().bikeInfraShare(), difficulty.classify(score), file);
        }
        return OK;
    }

    private static double parseKm(String text) {
        try {
            double km = Double.parseDouble(text.trim());
            if (km > 0 && km <= 300) {
                return km;
            }
        } catch (NumberFormatException e) {
            // fall through
        }
        throw new IllegalArgumentException("Expected a distance in km (0–300) but got '" + text + "'");
    }

    private static Hilliness parseHills(String text) {
        return switch (text.trim().toLowerCase(Locale.ROOT)) {
            case "flat" -> Hilliness.FLAT;
            case "some", "some-hills" -> Hilliness.SOME_HILLS;
            case "hilly" -> Hilliness.HILLY;
            default -> throw new IllegalArgumentException("--hills must be flat, some or hilly, not '" + text + "'");
        };
    }

    private int checkStairs(Options options) throws IOException {
        Path graphFile = options.existingFile("graph");
        int top = options.value("top").map(ImporterApp::parseCount).orElse(20);
        Graph graph = GraphFile.read(graphFile);
        List<BikeProfile> profiles = List.of(Profiles.create("city", true), Profiles.create("city", false));

        long start = System.nanoTime();
        StairsCheck.Report report = StairsCheck.run(graph, profiles);
        out.printf(Locale.ROOT, "Checked %,d flights of stairs (%,d dead ends skipped) in %.1f s%n",
                report.results().size() / profiles.size(), report.deadEnds(), (System.nanoTime() - start) / 1e9);

        for (BikeProfile profile : profiles) {
            String name = profile.toString();
            double[] detours = report.of(name, StairsCheck.Outcome.DETOUR).stream()
                    .mapToDouble(StairsCheck.Result::detourM).sorted().toArray();
            out.printf(Locale.ROOT, """
                              %s
                                way around found      %,6d   detour median %.0f m, 90%% %.0f m, over 1 km: %d
                                only link to an area  %,6d   of them %d to areas with %.0f m of way or more
                                end not rideable      %,6d
                                no route in same area %,6d
                            """, name, detours.length, percentile(detours, 0.5), percentile(detours, 0.9),
                    Arrays.stream(detours).filter(d -> d > StairsCheck.FLAG_DETOUR_M).count(),
                    report.of(name, StairsCheck.Outcome.ONLY_LINK).size(),
                    report.of(name, StairsCheck.Outcome.ONLY_LINK).stream().filter(StairsCheck.Result::flagged).count(),
                    StairsCheck.FLAG_ISLAND_M,
                    report.of(name, StairsCheck.Outcome.END_NOT_RIDEABLE).size(),
                    report.of(name, StairsCheck.Outcome.NO_ROUTE).size());
        }

        List<StairsCheck.Result> flagged = report.flagged();
        if (!flagged.isEmpty() && top > 0) {
            out.printf("Most suspicious (%d of %d flagged):%n", Math.min(top, flagged.size()), flagged.size());
            for (StairsCheck.Result r : flagged.subList(0, Math.min(top, flagged.size()))) {
                out.printf(Locale.ROOT, "  %-14s %.5f,%.5f → %.5f,%.5f  stairs %4.0f m  %s%n", r.profile(),
                        r.flight().a().lat(), r.flight().a().lon(), r.flight().b().lat(), r.flight().b().lon(),
                        r.flight().stairsM(), switch (r.outcome()) {
                            case DETOUR -> String.format(Locale.ROOT, "detour %,.0f m", r.detourM());
                            case ONLY_LINK -> String.format(Locale.ROOT, "only link to %,.0f m of way", r.islandM());
                            default -> "NO ROUTE";
                        });
            }
        }
        Path reportFile = Path.of(options.value("report").orElse("stairs-report.geojson"));
        Files.writeString(reportFile, StairsCheck.flaggedGeoJson(report), StandardCharsets.UTF_8);
        out.println("Wrote " + reportFile + " (open it on https://geojson.io)");

        long violations = report.stairsUsed();
        out.printf("Routes that use stairs: %d%s%n", violations, violations == 0 ? " ✓" : "  ← BUG: stairs must never be used");
        return violations == 0 ? OK : STAIRS_USED;
    }

    private static double percentile(double[] sorted, double p) {
        return sorted.length == 0 ? Double.NaN : sorted[(int) Math.min(sorted.length - 1, Math.floor(p * sorted.length))];
    }

    private static int parseCount(String text) {
        try {
            int n = Integer.parseInt(text.trim());
            if (n >= 0) {
                return n;
            }
        } catch (NumberFormatException e) {
            // fall through
        }
        throw new IllegalArgumentException("Expected a count but got '" + text + "'");
    }

    private static double distance(double lat, double lon, double[] point) {
        return bg.veloroute.core.geo.Geo.haversineM(lat, lon, point[0], point[1]);
    }

    static double[] parsePoint(String text) {
        String[] parts = text.split(",");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Expected lat,lon but got '" + text + "'");
        }
        try {
            return new double[]{Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim())};
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected lat,lon but got '" + text + "'");
        }
    }

    /** {@code --name value} options and {@code --flag} switches after the command word. */
    private record Options(Map<String, String> values, Set<String> flags) {

        static Options parse(String[] args, Set<String> allowedValues, Set<String> allowedFlags) {
            Map<String, String> values = new HashMap<>();
            Set<String> flags = new java.util.HashSet<>();
            for (int i = 1; i < args.length; i++) {
                if (!args[i].startsWith("--")) {
                    throw new IllegalArgumentException("Unexpected argument '" + args[i] + "'");
                }
                String name = args[i].substring(2);
                if (allowedFlags.contains(name)) {
                    flags.add(name);
                } else if (allowedValues.contains(name)) {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("--" + name + " needs a value");
                    }
                    values.put(name, args[++i]);
                } else {
                    throw new IllegalArgumentException("Unknown option --" + name);
                }
            }
            return new Options(values, flags);
        }

        Optional<String> value(String name) {
            return Optional.ofNullable(values.get(name));
        }

        String required(String name) {
            return value(name).orElseThrow(() -> new IllegalArgumentException("Missing --" + name));
        }

        Path existingFile(String name) {
            Path path = Path.of(required(name));
            if (!Files.isRegularFile(path)) {
                throw new IllegalArgumentException("File not found: " + path);
            }
            return path;
        }

        boolean flag(String name) {
            return flags.contains(name);
        }
    }
}
