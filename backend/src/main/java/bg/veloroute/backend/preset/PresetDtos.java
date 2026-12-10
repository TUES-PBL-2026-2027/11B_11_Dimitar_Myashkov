package bg.veloroute.backend.preset;

import bg.veloroute.backend.routing.RouteFeature;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Request and response bodies of {@code /api/presets}. */
public final class PresetDtos {

    public static final int MAX_COMMENT = 2000;

    private PresetDtos() {
    }

    /**
     * One preset in the catalogue list (without its line).
     *
     * @param start        [lon, lat] of the first point
     * @param averageStars 1–5, one decimal; absent before the first rating
     * @param fromYouM     metres from the {@code near} point to the start; only when {@code near} was given
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PresetSummary(long id, String name, String description, String area, String profile,
                                double distanceM, double ascentM, double descentM, double maxGrade,
                                double unpavedShare, double bikeInfraShare, String difficulty, double difficultyScore,
                                double[] start, Double averageStars, int ratings, Double fromYouM) {
    }

    /** The catalogue data of a preset, next to its route statistics. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PresetInfo(long id, String name, String description, String area,
                             List<double[]> waypoints, Double averageStars, int ratings) {
    }

    /**
     * A preset as a GeoJSON Feature, shaped like {@code /api/route}'s answer (same line and statistics,
     * elevation profile included) plus a {@code preset} property.
     */
    public record PresetFeature(String type, RouteFeature.LineString geometry, Properties properties) {

        public PresetFeature(RouteFeature route, PresetInfo preset) {
            this("Feature", route.geometry(), new Properties(route.properties(), preset));
        }

        public record Properties(@JsonUnwrapped RouteFeature.Properties route, PresetInfo preset) {
        }
    }

    /** The signed-in user's rating: 1–5 stars and an optional comment. Rating again replaces it. */
    public record RateRequest(@NotNull @Min(1) @Max(5) Integer stars,
                              @Size(max = MAX_COMMENT) String comment) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RatingView(String username, int stars, String comment, Instant createdAt, Instant updatedAt) {
    }

    /** All ratings of a preset, newest first. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Ratings(Double averageStars, int count, List<RatingView> ratings) {
    }
}
