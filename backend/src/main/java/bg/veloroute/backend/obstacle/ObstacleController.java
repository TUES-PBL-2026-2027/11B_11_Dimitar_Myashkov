package bg.veloroute.backend.obstacle;

import bg.veloroute.core.obstacle.ObstacleStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Obstacle reports: the map layer, reporting, votes and the moderators' review. */
@RestController
@RequestMapping("/api/obstacles")
public class ObstacleController {

    private final ObstacleService service;

    public ObstacleController(ObstacleService service) {
        this.service = service;
    }

    @Operation(summary = "Obstacle reports inside the visible map area, newest first")
    @GetMapping
    public List<ObstacleDtos.ObstacleView> inBox(
            @Parameter(description = "west,south,east,north") @RequestParam String bbox,
            @Parameter(description = "PENDING, ACTIVE and/or RESOLVED; default PENDING,ACTIVE")
            @RequestParam(defaultValue = "PENDING,ACTIVE") List<String> status) {
        Set<ObstacleStatus> statuses = status.stream()
                .flatMap(text -> List.of(text.split(",")).stream())
                .filter(text -> !text.isBlank())
                .map(ObstacleController::status)
                .collect(Collectors.toSet());
        if (statuses.isEmpty()) {
            throw new IllegalArgumentException("At least one status is needed");
        }
        return service.inBox(ObstacleQueries.Box.parse(bbox), statuses);
    }

    @Operation(summary = "The moderator's queue: reports waiting for a decision, oldest first",
            security = @SecurityRequirement(name = "bearer"))
    @GetMapping("/queue")
    public List<ObstacleDtos.ObstacleView> queue() {
        return service.queue();
    }

    @Operation(summary = "One obstacle report")
    @GetMapping("/{id}")
    public ObstacleDtos.ObstacleView get(@PathVariable long id) {
        return service.get(id);
    }

    @Operation(summary = "Report an obstacle (it waits for confirmations or a moderator)",
            security = @SecurityRequirement(name = "bearer"))
    @PostMapping
    public ResponseEntity<ObstacleDtos.ObstacleView> report(@AuthenticationPrincipal Jwt jwt,
                                                            @Valid @RequestBody ObstacleDtos.ReportRequest request) {
        ObstacleDtos.ObstacleView view = service.report(userId(jwt), request);
        var location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(view.id()).toUri();
        return ResponseEntity.created(location).body(view);
    }

    @Operation(summary = "Say whether an obstacle reported by someone else is still there",
            security = @SecurityRequirement(name = "bearer"))
    @PostMapping("/{id}/confirm")
    public ObstacleDtos.ObstacleView confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                            @Valid @RequestBody ObstacleDtos.VoteRequest request) {
        return service.vote(userId(jwt), id, request.stillThere());
    }

    @Operation(summary = "Approve (ACTIVE) or reject / close (RESOLVED) a report (moderators)",
            security = @SecurityRequirement(name = "bearer"))
    @PatchMapping("/{id}")
    public ObstacleDtos.ObstacleView review(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                           @Valid @RequestBody ObstacleDtos.ReviewRequest request) {
        return service.review(userId(jwt), id, request.status());
    }

    private static ObstacleStatus status(String text) {
        try {
            return ObstacleStatus.valueOf(text.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown status '" + text + "' (PENDING, ACTIVE or RESOLVED)");
        }
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
