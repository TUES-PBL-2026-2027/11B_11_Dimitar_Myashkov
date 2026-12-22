package bg.veloroute.backend.obstacle;

import bg.veloroute.backend.auth.InvalidLoginException;
import bg.veloroute.backend.graph.GraphService;
import bg.veloroute.backend.routing.OutsideMapException;
import bg.veloroute.backend.user.Role;
import bg.veloroute.backend.user.User;
import bg.veloroute.backend.user.UserRepository;
import bg.veloroute.core.obstacle.ObstacleStatus;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Obstacle reports: users report and vote, moderators decide. A report starts PENDING; enough "still
 * there" votes from other users (or a moderator) make it ACTIVE, and the router avoids it from then on;
 * enough "gone" votes (or a moderator) make it RESOLVED.
 */
@Service
public class ObstacleService {

    private final ObstacleReportRepository reports;
    private final ObstacleQueries queries;
    private final UserRepository users;
    private final GraphService graphService;
    private final ObstacleProperties properties;
    private final GeometryFactory geometry = new GeometryFactory(new PrecisionModel(), 4326);

    public ObstacleService(ObstacleReportRepository reports, ObstacleQueries queries, UserRepository users,
                           GraphService graphService, ObstacleProperties properties) {
        this.reports = reports;
        this.queries = queries;
        this.users = users;
        this.graphService = graphService;
        this.properties = properties;
    }

    public List<ObstacleDtos.ObstacleView> inBox(ObstacleQueries.Box box, Set<ObstacleStatus> statuses) {
        return queries.inBox(box, statuses);
    }

    public ObstacleDtos.ObstacleView get(long id) {
        return queries.view(id).orElseThrow(() -> new ObstacleExceptions.NotFound(id));
    }

    @Transactional
    public ObstacleDtos.ObstacleView report(long userId, ObstacleDtos.ReportRequest request) {
        User user = users.findById(userId).orElseThrow(InvalidLoginException::new);
        if (!graphService.require().area().contains(request.lat(), request.lon())) {
            throw new OutsideMapException("The obstacle is outside the map (VeloRoute covers Sofia).");
        }
        if (queries.reportsSince(userId, Instant.now().minus(Duration.ofHours(1))) >= properties.reportsPerHour()) {
            throw new ObstacleExceptions.TooManyReports(properties.reportsPerHour());
        }
        String description = request.description() == null || request.description().isBlank()
                ? null : request.description().strip();
        var point = geometry.createPoint(new Coordinate(request.lon(), request.lat()));
        ObstacleReport report = reports.saveAndFlush(new ObstacleReport(user, point, request.type(), description));
        return get(report.getId());
    }

    /** A user's "still there" or "gone"; may change the report's status. */
    @Transactional
    public ObstacleDtos.ObstacleView vote(long userId, long id, boolean stillThere) {
        ObstacleReport report = reports.findById(id).orElseThrow(() -> new ObstacleExceptions.NotFound(id));
        if (report.getReportedBy() != null && report.getReportedBy().getId() == userId) {
            throw new ObstacleExceptions.Conflict("You reported this obstacle; others have to confirm it.");
        }
        if (report.getStatus() == ObstacleStatus.RESOLVED) {
            throw new ObstacleExceptions.Conflict("This obstacle is already marked as gone.");
        }
        queries.vote(id, userId, stillThere);
        ObstacleQueries.Votes votes = queries.votes(id);
        ObstacleStatus next = statusAfterVotes(report.getStatus(), votes, properties);
        if (next != report.getStatus()) {
            report.changeStatus(next, null);
            reports.saveAndFlush(report);
        }
        return get(id);
    }

    /** What the votes make of a report: the rule in one place, tested on its own. */
    static ObstacleStatus statusAfterVotes(ObstacleStatus current, ObstacleQueries.Votes votes,
                                           ObstacleProperties properties) {
        boolean gone = votes.gone() >= properties.goneVotesToResolve() && votes.gone() > votes.stillThere();
        if (current != ObstacleStatus.RESOLVED && gone) {
            return ObstacleStatus.RESOLVED;
        }
        if (current == ObstacleStatus.PENDING && votes.stillThere() >= properties.confirmationsToActivate()) {
            return ObstacleStatus.ACTIVE;
        }
        return current;
    }

    /** A moderator approves (ACTIVE), rejects or closes (RESOLVED), or reopens (ACTIVE) a report. */
    @Transactional
    public ObstacleDtos.ObstacleView review(long moderatorId, long id, ObstacleStatus status) {
        // The role is checked in the database too: a token issued before a moderator lost the role still says so.
        User moderator = users.findById(moderatorId).filter(u -> u.getRole() == Role.MODERATOR)
                .orElseThrow(ObstacleExceptions.NotModerator::new);
        if (status == ObstacleStatus.PENDING) {
            throw new IllegalArgumentException("A report can be made ACTIVE or RESOLVED, not PENDING again");
        }
        ObstacleReport report = reports.findById(id).orElseThrow(() -> new ObstacleExceptions.NotFound(id));
        if (report.getStatus() != status) {
            report.changeStatus(status, moderator);
            reports.saveAndFlush(report);
        }
        return get(id);
    }

    public List<ObstacleDtos.ObstacleView> queue() {
        return queries.queue();
    }
}
