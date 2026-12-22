package bg.veloroute.backend.obstacle;

import bg.veloroute.core.obstacle.ObstacleStatus;
import bg.veloroute.core.obstacle.ObstacleType;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Request and response bodies of {@code /api/obstacles}. */
public final class ObstacleDtos {

    private ObstacleDtos() {
    }

    public record ReportRequest(@NotNull Double lat, @NotNull Double lon, @NotNull ObstacleType type,
                                @Size(max = ObstacleReport.MAX_DESCRIPTION) String description) {
    }

    /** A user's vote: is the obstacle still there? Voting again replaces the vote. */
    public record VoteRequest(@NotNull Boolean stillThere) {
    }

    /** A moderator's decision: ACTIVE (approve, or reopen) or RESOLVED (reject, or close). */
    public record ReviewRequest(@NotNull ObstacleStatus status) {
    }

    /**
     * @param stillThere votes that it is still there
     * @param gone       votes that it is gone
     * @param reportedBy the reporter's username; only in the moderator's queue
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ObstacleView(long id, ObstacleType type, ObstacleStatus status, double lat, double lon,
                               String description, Instant createdAt, int stillThere, int gone, String reportedBy) {
    }
}
