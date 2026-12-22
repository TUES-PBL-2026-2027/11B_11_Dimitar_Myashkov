package bg.veloroute.backend.routing;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** A→B bike routes that never use stairs. Public: no sign-in needed. */
@RestController
@RequestMapping("/api/route")
public class RouteController {

    static final MediaType GPX = MediaType.parseMediaType("application/gpx+xml");

    private final RouteService routeService;
    private final RouteJson json;

    public RouteController(RouteService routeService, RouteJson json) {
        this.routeService = routeService;
        this.json = json;
    }

    @Operation(summary = "Bike route from A to B as a GeoJSON Feature with statistics and elevation profile")
    @GetMapping(produces = {"application/geo+json", MediaType.APPLICATION_JSON_VALUE})
    public RouteFeature route(
            @Parameter(description = "start as lat,lon", example = "42.6977,23.3219") @RequestParam String from,
            @Parameter(description = "destination as lat,lon", example = "42.6680,23.3060") @RequestParam String to,
            @Parameter(description = "city, mountain or cargo") @RequestParam(defaultValue = "city") String profile,
            @Parameter(description = "allow pushing the bike up to 50 m at a time on footways")
            @RequestParam(defaultValue = "true") boolean pushing) {
        return json.feature(routeService.route(request(from, to, profile, pushing)));
    }

    @Operation(summary = "The same route as a GPX 1.1 track")
    @GetMapping(value = "/gpx", produces = "application/gpx+xml")
    public ResponseEntity<byte[]> gpx(@RequestParam String from, @RequestParam String to,
                                      @RequestParam(defaultValue = "city") String profile,
                                      @RequestParam(defaultValue = "true") boolean pushing) {
        RouteResult result = routeService.route(request(from, to, profile, pushing));
        byte[] body = result.route().toGpx("VeloRoute " + result.bike().apiName()).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(GPX)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("veloroute.gpx").build().toString())
                .body(body);
    }

    private static RouteRequest request(String from, String to, String profile, boolean pushing) {
        return new RouteRequest(LatLon.parse(from), LatLon.parse(to), BikeType.parse(profile), pushing);
    }
}
