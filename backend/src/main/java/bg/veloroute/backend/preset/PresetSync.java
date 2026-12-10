package bg.veloroute.backend.preset;

import bg.veloroute.backend.graph.RoadNetwork;
import bg.veloroute.backend.graph.RoadNetworkReady;
import bg.veloroute.backend.routing.RouteResult;
import bg.veloroute.core.difficulty.DifficultyCalculator;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.routing.RouteStats;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Brings {@code preset_routes} in line with {@code presets.json} whenever a road graph is put into
 * service: every preset is routed through its waypoints on the new graph, and its line, numbers and
 * difficulty are stored (inserted, or updated by name). A preset that cannot be routed keeps what was
 * stored before. Presets that are no longer in the file are only reported, never deleted, because their
 * ratings are users' data: delete them by hand if that is meant.
 *
 * <p>With several API replicas each one loads the graph; a PostgreSQL advisory lock lets one write and
 * the others skip.
 */
@Component
public class PresetSync {

    private static final Logger log = LoggerFactory.getLogger(PresetSync.class);

    /** Key of the advisory lock: "VeloPres" in ASCII. */
    static final long LOCK_KEY = 0x56656C6F50726573L;

    private final PresetProperties properties;
    private final ResourceLoader resources;
    private final JsonMapper json;
    private final PresetRouteRepository repository;
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final DifficultyCalculator difficulty = new DifficultyCalculator();
    private final GeometryFactory geometry = new GeometryFactory(new PrecisionModel(), 4326);

    public PresetSync(PresetProperties properties, ResourceLoader resources, JsonMapper json,
                      PresetRouteRepository repository, JdbcClient jdbc, TransactionTemplate transaction) {
        this.properties = properties;
        this.resources = resources;
        this.json = json;
        this.repository = repository;
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    /** The file: an optional note for its readers and the presets. */
    record PresetFile(String about, List<PresetDefinition> presets) {
    }

    /**
     * @param stored    presets written in this run
     * @param failed    presets that could not be routed, with the reason
     * @param notInFile presets in the database that the file no longer has
     * @param skipped   another replica held the lock, nothing was written
     */
    public record Report(int stored, List<String> failed, List<String> notInFile, boolean skipped) {
    }

    @EventListener
    public void onNetworkReady(RoadNetworkReady event) {
        if (!properties.syncOnGraphLoad()) {
            return;
        }
        try {
            Report report = sync(event.network());
            if (report.skipped()) {
                log.info("Preset routes: another instance is updating them");
                return;
            }
            log.info("Preset routes: {} stored from {}", report.stored(), properties.source());
            report.failed().forEach(reason -> log.warn("Preset route not updated: {}", reason));
            if (!report.notInFile().isEmpty()) {
                log.warn("Preset routes no longer in {} (kept with their ratings; delete by hand if meant): {}",
                        properties.source(), report.notInFile());
            }
        } catch (RuntimeException e) {
            // The API works without presets; never let this stop the graph from serving routes.
            log.error("Could not update the preset routes from {}", properties.source(), e);
        }
    }

    public Report sync(RoadNetwork network) {
        List<PresetDefinition> definitions = read();
        List<PresetDefinition> routable = new ArrayList<>();
        List<RouteResult> routes = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        // Routing takes a moment per preset: done before the transaction, which then only writes.
        for (PresetDefinition definition : definitions) {
            try {
                routes.add(PresetRouting.route(network, definition.name(), definition.bike(), definition.points()));
                routable.add(definition);
            } catch (PresetRoutingException e) {
                failed.add(e.getMessage());
            }
        }
        return transaction.execute(status -> {
            Boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(:key)").param("key", LOCK_KEY)
                    .query(Boolean.class).single();
            if (!Boolean.TRUE.equals(locked)) {
                return new Report(0, failed, List.of(), true);
            }
            for (int i = 0; i < routable.size(); i++) {
                store(routable.get(i), routes.get(i));
            }
            Set<String> names = new HashSet<>();
            definitions.forEach(d -> names.add(d.name()));
            List<String> notInFile = repository.findAll().stream().map(PresetRoute::getName)
                    .filter(name -> !names.contains(name)).sorted().toList();
            return new Report(routable.size(), failed, notInFile, false);
        });
    }

    List<PresetDefinition> read() {
        Resource resource = resources.getResource(properties.source());
        if (!resource.exists()) {
            log.warn("No preset routes: {} does not exist", properties.source());
            return List.of();
        }
        PresetFile file;
        try (InputStream in = resource.getInputStream()) {
            file = json.readValue(in, PresetFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + properties.source(), e);
        }
        List<PresetDefinition> presets = file.presets() == null ? List.of() : file.presets();
        Set<String> seen = new HashSet<>();
        for (PresetDefinition preset : presets) {
            if (!seen.add(preset.name())) {
                throw new IllegalArgumentException("Two presets are named '" + preset.name() + "'");
            }
        }
        return presets;
    }

    private void store(PresetDefinition definition, RouteResult result) {
        PresetRoute preset = repository.findByName(definition.name())
                .orElseGet(() -> new PresetRoute(definition.name()));
        RouteStats stats = result.route().stats();
        double score = difficulty.score(stats);
        var numbers = new PresetRoute.Numbers(decimal(stats.distanceM(), 1), decimal(stats.ascentM(), 1),
                decimal(stats.descentM(), 1), decimal(stats.maxGrade(), 1), decimal(stats.unevenShare(), 3),
                decimal(stats.bikeInfraShare(), 3), decimal(score, 1), difficulty.classify(score));
        List<Point> waypoints = definition.points().stream()
                .map(p -> geometry.createPoint(new Coordinate(p.lon(), p.lat()))).toList();
        preset.update(definition.description(), definition.area(), definition.bike(), line(result), waypoints,
                numbers);
        repository.save(preset);
    }

    private LineString line(RouteResult result) {
        List<Node> nodes = result.route().nodes();
        Coordinate[] coordinates = nodes.stream().map(n -> new Coordinate(n.lon(), n.lat())).toArray(Coordinate[]::new);
        return geometry.createLineString(coordinates);
    }

    private static BigDecimal decimal(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}
