package bg.veloroute.importer;

import bg.veloroute.core.difficulty.DifficultyCalculator;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.GraphFile;
import bg.veloroute.core.graph.WayType;
import bg.veloroute.core.profile.BikeProfile;
import bg.veloroute.core.profile.Profiles;
import bg.veloroute.core.routing.Route;
import bg.veloroute.core.routing.Router;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Command-line entry point.
 *
 * <pre>
 * java -jar veloroute-importer.jar build --osm bulgaria-latest.osm.pbf --dem tile.tif --out graph.bin
 * java -jar veloroute-importer.jar route --graph graph.bin --from 42.6977,23.3219 --to 42.6680,23.3060
 * </pre>
 */
public final class ImporterApp {

    static final int OK = 0;
    static final int NO_ROUTE = 1;
    static final int USAGE = 2;
    static final int FAILED = 3;

    private static final String USAGE_TEXT = """
            Usage:
              build --osm <file.osm.pbf> --dem <tile.tif> --out <graph.bin> [--bbox minLat,minLon,maxLat,maxLon]
                  Builds the road graph. The default area is Sofia (42.55,23.18,42.80,23.48).
              route --graph <graph.bin> --from <lat,lon> --to <lat,lon> [--profile city|mountain|cargo] [--strict]
                    [--geojson <file>] [--gpx <file>]
                  Finds a route and prints its statistics. Writes route.geojson unless --geojson says otherwise.
                  --strict forbids pushing the bike on footways.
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
        Optional<Route> found = new Router(graph).route(from[0], from[1], to[0], to[1], profile);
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
        out.printf(Locale.ROOT, """
                        Route (%s), found in %.0f ms
                          distance         %.2f km
                          climb / descent  +%.0f m / -%.0f m
                          max grade        %.1f %%
                          bike lanes/parks %.0f %%
                          uneven surface   %.0f %%
                          difficulty       %s (score %.1f)
                          stairs           %d
                          snapped start    %.0f m from the point
                          snapped end      %.0f m from the point
                        """,
                profile, ms, route.distanceM() / 1000, route.ascentM(), route.descentM(), route.maxGrade(),
                100 * route.bikeInfraShare(), 100 * route.unevenShare(), difficulty.classify(score), score, stairs,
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
