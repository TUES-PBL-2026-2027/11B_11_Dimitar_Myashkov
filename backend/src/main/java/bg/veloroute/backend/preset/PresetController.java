package bg.veloroute.backend.preset;

import bg.veloroute.backend.routing.LatLon;
import bg.veloroute.core.difficulty.Difficulty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** The catalogue of preset routes, rated by difficulty, and users' ratings of them. */
@RestController
@RequestMapping("/api/presets")
public class PresetController {

    private final PresetService service;

    public PresetController(PresetService service) {
        this.service = service;
    }

    @Operation(summary = "Preset routes, easiest first (or nearest first with 'near')")
    @GetMapping
    public List<PresetDtos.PresetSummary> list(
            @Parameter(description = "EASY, MEDIUM or HARD; may be repeated or comma-separated")
            @RequestParam(required = false) List<String> difficulty,
            @RequestParam(required = false) Double minKm,
            @RequestParam(required = false) Double maxKm,
            @Parameter(description = "lat,lon: only presets starting near this point")
            @RequestParam(required = false) String near,
            @RequestParam(defaultValue = "10") double radiusKm) {
        Set<Difficulty> difficulties = difficulty == null ? Set.of() : difficulty.stream()
                .flatMap(text -> List.of(text.split(",")).stream())
                .filter(text -> !text.isBlank())
                .map(PresetController::difficulty)
                .collect(Collectors.toSet());
        return service.list(new PresetFilter(difficulties, minKm, maxKm, near == null ? null : LatLon.parse(near),
                radiusKm));
    }

    @Operation(summary = "One preset route as GeoJSON, with statistics, elevation profile and rating")
    @GetMapping(value = "/{id}", produces = {"application/geo+json", MediaType.APPLICATION_JSON_VALUE})
    public PresetDtos.PresetFeature detail(@PathVariable long id) {
        return service.detail(id);
    }

    @Operation(summary = "All ratings and comments of a preset route, newest first")
    @GetMapping("/{id}/ratings")
    public PresetDtos.Ratings ratings(@PathVariable long id) {
        return service.ratings(id);
    }

    @Operation(summary = "Rate a preset route (again): 1–5 stars and an optional comment",
            security = @SecurityRequirement(name = "bearer"))
    @PutMapping("/{id}/rating")
    public PresetDtos.RatingView rate(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                      @Valid @RequestBody PresetDtos.RateRequest request) {
        return service.rate(userId(jwt), id, request);
    }

    @Operation(summary = "Take back my rating of a preset route", security = @SecurityRequirement(name = "bearer"))
    @DeleteMapping("/{id}/rating")
    public ResponseEntity<Void> deleteRating(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        service.deleteRating(userId(jwt), id);
        return ResponseEntity.noContent().build();
    }

    private static Difficulty difficulty(String text) {
        try {
            return Difficulty.valueOf(text.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown difficulty '" + text + "' (EASY, MEDIUM or HARD)");
        }
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
