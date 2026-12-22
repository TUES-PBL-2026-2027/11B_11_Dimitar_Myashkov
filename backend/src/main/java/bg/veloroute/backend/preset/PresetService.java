package bg.veloroute.backend.preset;

import bg.veloroute.backend.graph.GraphService;
import bg.veloroute.backend.graph.RoadNetwork;
import bg.veloroute.backend.routing.LatLon;
import bg.veloroute.backend.routing.NoRouteException;
import bg.veloroute.backend.routing.RouteFeature;
import bg.veloroute.backend.routing.RouteJson;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The catalogue of preset routes and their ratings. A preset's detail is routed again through its
 * waypoints on the graph in memory, which gives the full line with elevations and the elevation
 * profile; the result is kept until the graph or the preset changes.
 */
@Service
public class PresetService {

    private final PresetRouteRepository repository;
    private final PresetQueries queries;
    private final GraphService graphService;
    private final RouteJson json;
    private final Map<Long, Cached> routes = new ConcurrentHashMap<>();

    /** A routed preset, valid for this network and this version of the preset. */
    private record Cached(RoadNetwork network, Instant updatedAt, RouteFeature feature) {
    }

    public PresetService(PresetRouteRepository repository, PresetQueries queries, GraphService graphService,
                         RouteJson json) {
        this.repository = repository;
        this.queries = queries;
        this.graphService = graphService;
        this.json = json;
    }

    public List<PresetDtos.PresetSummary> list(PresetFilter filter) {
        return queries.list(filter);
    }

    @Transactional(readOnly = true)
    public PresetDtos.PresetFeature detail(long id) {
        PresetRoute preset = repository.findWithWaypointsById(id).orElseThrow(() -> new PresetNotFoundException(id));
        RouteFeature route = route(preset);
        PresetQueries.Totals totals = queries.totals(id);
        List<double[]> waypoints = preset.getWaypoints().stream().map(p -> new double[] {p.getX(), p.getY()}).toList();
        var info = new PresetDtos.PresetInfo(id, preset.getName(), preset.getDescription(), preset.getArea(),
                waypoints, totals.averageStars(), totals.count());
        return new PresetDtos.PresetFeature(route, info);
    }

    public PresetDtos.Ratings ratings(long id) {
        requireExists(id);
        PresetQueries.Totals totals = queries.totals(id);
        return new PresetDtos.Ratings(totals.averageStars(), totals.count(), queries.ratings(id));
    }

    public PresetDtos.RatingView rate(long userId, long id, PresetDtos.RateRequest request) {
        requireExists(id);
        String comment = request.comment() == null || request.comment().isBlank() ? null : request.comment().strip();
        return queries.rate(userId, id, request.stars(), comment);
    }

    public void deleteRating(long userId, long id) {
        requireExists(id);
        queries.deleteRating(userId, id);
    }

    private void requireExists(long id) {
        if (!repository.existsById(id)) {
            throw new PresetNotFoundException(id);
        }
    }

    private RouteFeature route(PresetRoute preset) {
        RoadNetwork network = graphService.require();
        Cached cached = routes.get(preset.getId());
        if (cached != null && cached.network() == network && cached.updatedAt().equals(preset.getUpdatedAt())) {
            return cached.feature();
        }
        List<LatLon> points = preset.getWaypoints().stream().map(PresetService::latLon).toList();
        RouteFeature feature;
        try {
            feature = json.feature(PresetRouting.route(network, preset.getName(), preset.getProfile(), points));
        } catch (PresetRoutingException e) {
            // Only if the map changed so much that the preset no longer works (the sync reports it too).
            throw new NoRouteException("This preset route cannot be followed on the current map.", false);
        }
        routes.put(preset.getId(), new Cached(network, preset.getUpdatedAt(), feature));
        return feature;
    }

    private static LatLon latLon(Point point) {
        return new LatLon(point.getY(), point.getX());
    }
}
