package bg.veloroute.backend.saved;

import bg.veloroute.backend.routing.RouteFeature;
import bg.veloroute.backend.routing.TripMode;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Request and response bodies of {@code /api/saved-routes}. */
public final class SavedRouteDtos {

    /** At most this many points per saved line (a 300 km trip has about 20 000). */
    public static final int MAX_POINTS = 50_000;

    private SavedRouteDtos() {
    }

    /**
     * What the client saves: the line and stats it got from {@code /api/route} or {@code /api/trip}.
     *
     * @param coordinates the route's positions, [lon, lat] or [lon, lat, elevation]
     * @param trip        trip settings, or null for a plain A→B route
     */
    public record SaveRequest(@NotBlank @Size(max = 100) String name,
                              @NotBlank String profile,
                              boolean pushing,
                              @NotNull @Size(min = 2, max = MAX_POINTS) List<double[]> coordinates,
                              @NotNull @PositiveOrZero Double distanceM,
                              @NotNull @PositiveOrZero Double ascentM,
                              @NotNull @PositiveOrZero Double descentM,
                              @Valid TripSettings trip) {
    }

    /**
     * @param stop the stop of a round trip as [lon, lat]; only for {@code ROUND_TRIP}
     */
    public record TripSettings(@NotNull TripMode mode,
                               @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("300") Double km,
                               @NotBlank String hills,
                               double[] stop) {
    }

    /** A saved route; {@code geometry} only in the single-route response, not in the list. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SavedRouteView(long id, String name, String profile, boolean pushing, double distanceM,
                                 double ascentM, double descentM, TripView trip, Instant createdAt,
                                 RouteFeature.LineString geometry) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TripView(String mode, double km, String hills, double[] stop) {
    }
}
