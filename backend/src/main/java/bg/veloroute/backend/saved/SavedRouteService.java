package bg.veloroute.backend.saved;

import bg.veloroute.backend.auth.InvalidLoginException;
import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.backend.routing.HillinessParam;
import bg.veloroute.backend.routing.RouteFeature;
import bg.veloroute.backend.routing.TripMode;
import bg.veloroute.backend.user.User;
import bg.veloroute.backend.user.UserRepository;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** A user's saved routes. Every operation is limited to the signed-in user's own routes. */
@Service
public class SavedRouteService {

    /** WGS 84, the SRID of every geometry column. */
    static final int SRID = 4326;

    private final SavedRouteRepository routes;
    private final UserRepository users;
    private final GeometryFactory geometry = new GeometryFactory(new PrecisionModel(), SRID);

    public SavedRouteService(SavedRouteRepository routes, UserRepository users) {
        this.routes = routes;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<SavedRouteDtos.SavedRouteView> list(long userId) {
        return routes.findByUserIdOrderByCreatedAtDesc(userId).stream().map(r -> view(r, false)).toList();
    }

    @Transactional(readOnly = true)
    public SavedRouteDtos.SavedRouteView get(long userId, long id) {
        return routes.findByIdAndUserId(id, userId).map(r -> view(r, true))
                .orElseThrow(() -> new SavedRouteNotFoundException(id));
    }

    @Transactional
    public SavedRouteDtos.SavedRouteView save(long userId, SavedRouteDtos.SaveRequest request) {
        User user = users.findById(userId).orElseThrow(InvalidLoginException::new);
        SavedRoute route = new SavedRoute(user, request.name().trim(), line(request.coordinates()),
                BikeType.parse(request.profile()), request.pushing(),
                decimal(request.distanceM()), decimal(request.ascentM()), decimal(request.descentM()));
        SavedRouteDtos.TripSettings trip = request.trip();
        if (trip != null) {
            boolean roundTrip = trip.mode() == TripMode.ROUND_TRIP;
            if (roundTrip != (trip.stop() != null)) {
                throw new IllegalArgumentException("A stop is given for a round trip, and only for one");
            }
            route.asTrip(trip.mode(), decimal(trip.km()), HillinessParam.parse(trip.hills()),
                    roundTrip ? point(trip.stop()) : null);
        }
        return view(routes.saveAndFlush(route), true);
    }

    @Transactional
    public void delete(long userId, long id) {
        SavedRoute route = routes.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new SavedRouteNotFoundException(id));
        routes.delete(route);
    }

    private LineString line(List<double[]> positions) {
        List<Coordinate> coordinates = new ArrayList<>(positions.size());
        for (double[] position : positions) {
            coordinates.add(coordinate(position));
        }
        return geometry.createLineString(coordinates.toArray(Coordinate[]::new));
    }

    private Point point(double[] position) {
        return geometry.createPoint(coordinate(position));
    }

    /** [lon, lat] or [lon, lat, elevation]; only the first two are stored (the columns are 2D). */
    private static Coordinate coordinate(double[] position) {
        if (position == null || position.length < 2) {
            throw new IllegalArgumentException("Each position must be [lon, lat]");
        }
        double lon = position[0];
        double lat = position[1];
        if (!(lon >= -180 && lon <= 180) || !(lat >= -90 && lat <= 90)) {
            throw new IllegalArgumentException("Position out of range: [" + lon + ", " + lat + "]");
        }
        return new Coordinate(lon, lat);
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
    }

    private static SavedRouteDtos.SavedRouteView view(SavedRoute route, boolean withGeometry) {
        SavedRouteDtos.TripView trip = route.getTripMode() == null ? null : new SavedRouteDtos.TripView(
                route.getTripMode().name(), route.getTargetKm().doubleValue(),
                HillinessParam.apiName(route.getHilliness()),
                route.getStopLocation() == null ? null
                        : new double[] {route.getStopLocation().getX(), route.getStopLocation().getY()});
        RouteFeature.LineString line = null;
        if (withGeometry) {
            List<double[]> coordinates = new ArrayList<>();
            for (Coordinate c : route.getGeometry().getCoordinates()) {
                coordinates.add(new double[] {c.getX(), c.getY()});
            }
            line = new RouteFeature.LineString(coordinates);
        }
        return new SavedRouteDtos.SavedRouteView(route.getId(), route.getName(), route.getProfile().apiName(),
                route.isAllowPushing(), route.getDistanceM().doubleValue(), route.getAscentM().doubleValue(),
                route.getDescentM().doubleValue(), trip, route.getCreatedAt(), line);
    }
}
