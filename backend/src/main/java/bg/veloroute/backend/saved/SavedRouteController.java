package bg.veloroute.backend.saved;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;

/** The signed-in user's saved routes and trips. */
@RestController
@RequestMapping("/api/saved-routes")
@SecurityRequirement(name = "bearer")
public class SavedRouteController {

    private final SavedRouteService service;

    public SavedRouteController(SavedRouteService service) {
        this.service = service;
    }

    @Operation(summary = "My saved routes, newest first (without their lines)")
    @GetMapping
    public List<SavedRouteDtos.SavedRouteView> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(userId(jwt));
    }

    @Operation(summary = "One saved route with its line")
    @GetMapping("/{id}")
    public SavedRouteDtos.SavedRouteView get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return service.get(userId(jwt), id);
    }

    @Operation(summary = "Save a route or trip received from /api/route or /api/trip")
    @PostMapping
    public ResponseEntity<SavedRouteDtos.SavedRouteView> save(@AuthenticationPrincipal Jwt jwt,
                                                              @Valid @RequestBody SavedRouteDtos.SaveRequest request) {
        SavedRouteDtos.SavedRouteView saved = service.save(userId(jwt), request);
        var location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(saved.id()).toUri();
        return ResponseEntity.created(location).body(saved);
    }

    @Operation(summary = "Delete one of my saved routes")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        service.delete(userId(jwt), id);
        return ResponseEntity.noContent().build();
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
