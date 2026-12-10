package bg.veloroute.backend.graph;

import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.GraphFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds the road graph in memory. It is loaded in the background once the application has started,
 * so the process is alive at once while readiness ({@link GraphHealthIndicator}) waits for the graph.
 */
@Service
public class GraphService {

    private static final Logger log = LoggerFactory.getLogger(GraphService.class);

    /** What the service is doing; exactly one of network / error is set once loading has finished. */
    public enum State { LOADING, READY, FAILED }

    private final GraphProperties properties;
    private final ApplicationEventPublisher events;
    private final AtomicReference<RoadNetwork> network = new AtomicReference<>();
    private volatile State state = State.LOADING;
    private volatile String error;

    @Autowired
    public GraphService(GraphProperties properties, ApplicationEventPublisher events) {
        this.properties = properties;
        this.events = events;
    }

    /** Without listeners: for unit tests. */
    public GraphService(GraphProperties properties) {
        this(properties, event -> { });
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadInBackground() {
        if (!properties.loadOnStartup()) {
            return;
        }
        Thread.ofVirtual().name("graph-loader").start(this::load);
    }

    /** Reads {@code graph.bin}; on failure the service stays not ready and reports why. */
    void load() {
        var path = properties.path();
        long started = System.nanoTime();
        try {
            if (!Files.isRegularFile(path)) {
                throw new IOException("graph file not found: " + path.toAbsolutePath());
            }
            Graph graph = GraphFile.read(path);
            RoadNetwork loaded = RoadNetwork.of(graph);
            warmUp(loaded);
            log.info("Road graph loaded from {}: {} nodes, {} edges in {} ms", path, graph.nodeCount(),
                    graph.edgeCount(), (System.nanoTime() - started) / 1_000_000);
            use(loaded);
        } catch (IOException | RuntimeException e) {
            log.error("Could not load the road graph from {}", path, e);
            fail(e.getMessage());
        }
    }

    /** Marks loading as failed, unless a graph has been put into service in the meantime. */
    private synchronized void fail(String message) {
        if (network.get() == null) {
            error = message;
            state = State.FAILED;
        }
    }

    /** Puts a graph into service (also used by tests with hand-built graphs). */
    public void use(Graph graph) {
        use(RoadNetwork.of(graph));
    }

    private void use(RoadNetwork loaded) {
        synchronized (this) {
            network.set(loaded);
            error = null;
            state = State.READY;
        }
        // Outside the lock: listeners (the preset sync) may take seconds and must not block requests.
        events.publishEvent(new RoadNetworkReady(loaded));
    }

    /**
     * Finds each profile's main network now (a second or two each), so that the first requests after
     * startup are as fast as the rest; readiness waits for it.
     */
    private static void warmUp(RoadNetwork network) {
        for (BikeType bike : BikeType.values()) {
            for (boolean pushing : new boolean[] {true, false}) {
                network.router().areas(bike.profile(pushing));
            }
        }
    }

    public State state() {
        return state;
    }

    public Optional<String> error() {
        return Optional.ofNullable(error);
    }

    public Optional<RoadNetwork> network() {
        return Optional.ofNullable(network.get());
    }

    /** The loaded network, or {@link GraphNotReadyException} while it is not there. */
    public RoadNetwork require() {
        RoadNetwork current = network.get();
        if (current == null) {
            throw new GraphNotReadyException(state == State.FAILED
                    ? "The road graph could not be loaded."
                    : "The road graph is still loading; try again in a few seconds.");
        }
        return current;
    }
}
