package bg.veloroute.backend.routing;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Trips of a chosen length that never use the same street or junction twice. Public.
 * With {@code to}: A→B; with {@code stop}: there and back by different ways; with neither: a loop.
 */
@RestController
@RequestMapping("/api/trip")
public class TripController {

    private final RouteService routeService;
    private final RouteJson json;

    public TripController(RouteService routeService, RouteJson json) {
        this.routeService = routeService;
        this.json = json;
    }

    @Operation(summary = "Up to 3 trip alternatives of about the given length, as a GeoJSON FeatureCollection")
    @GetMapping(produces = {"application/geo+json", "application/json"})
    public TripCollection trip(
            @Parameter(description = "start (home) as lat,lon", example = "42.6977,23.3219") @RequestParam String from,
            @Parameter(description = "destination for an A→B trip") @RequestParam(required = false) String to,
            @Parameter(description = "stop for a round trip (e.g. a shop)") @RequestParam(required = false) String stop,
            @Parameter(description = "wanted length in km", example = "10") @RequestParam double km,
            @Parameter(description = "flat, some or hilly") @RequestParam(defaultValue = "flat") String hills,
            @RequestParam(defaultValue = "city") String profile,
            @RequestParam(defaultValue = "true") boolean pushing) {
        TripRequest request = new TripRequest(LatLon.parse(from), to == null ? null : LatLon.parse(to),
                stop == null ? null : LatLon.parse(stop), km, HillinessParam.parse(hills),
                BikeType.parse(profile), pushing);
        return json.trips(request, routeService.trip(request));
    }
}
