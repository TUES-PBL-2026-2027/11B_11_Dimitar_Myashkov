package bg.veloroute.importer;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.GraphFile;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.graph.WayType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static bg.veloroute.importer.TestOsm.lat;
import static bg.veloroute.importer.TestOsm.lon;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImporterAppTest {

    @TempDir
    Path dir;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private Path graphFile;

    /** A 300 m street with stairs as a 50 m shortcut between its ends. */
    @BeforeEach
    void writeGraph() throws IOException {
        Node a = new Node(1, lat(0), lon(0), 600);
        Node b = new Node(2, lat(0), lon(300), 600);
        Node c = new Node(3, lat(100), lon(150), 600);
        Graph graph = Graph.builder()
                .addTwoWay(Edge.between(a, c).build())
                .addTwoWay(Edge.between(c, b).build())
                .addTwoWay(Edge.between(a, b).wayType(WayType.STEPS).build())
                .build();
        graphFile = dir.resolve("graph.bin");
        GraphFile.write(graph, graphFile);
    }

    private int run(String... args) {
        return new ImporterApp(new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)).run(args);
    }

    private static String point(double northM, double eastM) {
        return String.format(Locale.ROOT, "%.7f,%.7f", lat(northM), lon(eastM));
    }

    @Test
    void routeCommandPrintsStatisticsAndWritesFiles() throws IOException {
        Path geoJson = dir.resolve("r.geojson");
        Path gpx = dir.resolve("r.gpx");

        int code = run("route", "--graph", graphFile.toString(), "--from", point(0, 0), "--to", point(0, 300),
                "--geojson", geoJson.toString(), "--gpx", gpx.toString());

        String output = out.toString(StandardCharsets.UTF_8);
        assertEquals(ImporterApp.OK, code, err.toString(StandardCharsets.UTF_8));
        assertTrue(output.contains("stairs           0"), output);
        assertTrue(output.contains("distance"), output);
        assertTrue(Files.readString(geoJson).contains("LineString"));
        assertTrue(Files.readString(gpx).contains("<trkpt"));
    }

    @Test
    void reportsWhenThereIsNoRoute() throws IOException {
        Node a = new Node(1, lat(0), lon(0), 600);
        Node b = new Node(2, lat(0), lon(50), 600);
        Path stairsOnly = dir.resolve("stairs.bin");
        GraphFile.write(Graph.builder().addTwoWay(Edge.between(a, b).wayType(WayType.STEPS).build()).build(), stairsOnly);

        int code = run("route", "--graph", stairsOnly.toString(), "--from", point(0, 0), "--to", point(0, 50),
                "--strict", "--geojson", dir.resolve("x.geojson").toString());

        assertEquals(ImporterApp.NO_ROUTE, code);
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("without --strict"));
        assertTrue(Files.notExists(dir.resolve("x.geojson")));
    }

    @Test
    void checkStairsPassesWhenRoutesGoAroundTheStairs() throws IOException {
        Path report = dir.resolve("stairs.geojson");

        int code = run("check-stairs", "--graph", graphFile.toString(), "--report", report.toString());

        String output = out.toString(StandardCharsets.UTF_8);
        assertEquals(ImporterApp.OK, code, output + err.toString(StandardCharsets.UTF_8));
        assertTrue(output.contains("Checked 1 flights of stairs"), output);
        assertTrue(output.contains("Routes that use stairs: 0"), output);
        assertTrue(Files.readString(report).contains("FeatureCollection"));
    }

    @Test
    void tripCommandWritesEachAlternative() throws IOException {
        // The fixture is a 300 m triangle with stairs; ask for an A→B trip of 0.3 km.
        String prefix = dir.resolve("t").toString();

        int code = run("trip", "--graph", graphFile.toString(), "--from", point(0, 0), "--to", point(0, 300),
                "--km", "0.3", "--out", prefix);

        String output = out.toString(StandardCharsets.UTF_8);
        assertEquals(ImporterApp.OK, code, output + err.toString(StandardCharsets.UTF_8));
        assertTrue(output.contains("A to B"), output);
        assertTrue(Files.readString(Path.of(prefix + "-1.geojson")).contains("LineString"));
    }

    @Test
    void tripCommandRejectsBadOptions() {
        assertEquals(ImporterApp.USAGE, run("trip", "--graph", graphFile.toString(), "--from", point(0, 0),
                "--to", point(0, 300), "--stop", point(100, 150), "--km", "5"));
        assertEquals(ImporterApp.USAGE, run("trip", "--graph", graphFile.toString(), "--from", point(0, 0),
                "--km", "-2"));
        assertEquals(ImporterApp.USAGE, run("trip", "--graph", graphFile.toString(), "--from", point(0, 0),
                "--km", "5", "--hills", "steep"));
    }

    @Test
    void usageErrorsExplainWhatIsWrong() {
        assertEquals(ImporterApp.USAGE, run());
        assertEquals(ImporterApp.USAGE, run("fly"));
        assertEquals(ImporterApp.USAGE, run("route", "--graph", graphFile.toString(), "--from", "42.7"));
        assertEquals(ImporterApp.USAGE, run("route", "--graph", graphFile.toString(),
                "--from", point(0, 0), "--to", point(0, 300), "--profile", "tandem"));
        assertEquals(ImporterApp.USAGE, run("route", "--graph", dir.resolve("missing.bin").toString(),
                "--from", point(0, 0), "--to", point(0, 300)));
        assertEquals(ImporterApp.USAGE, run("build", "--osm", "x.pbf", "--colour", "red"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("Usage:"));
    }

    @Test
    void parsesPoints() {
        double[] p = ImporterApp.parsePoint(" 42.6977 , 23.3219 ");
        assertEquals(42.6977, p[0]);
        assertEquals(23.3219, p[1]);
    }
}
