package bg.veloroute.backend.obstacle;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * When users' votes change an obstacle report, and how often one may report. A moderator's decision
 * always counts on its own.
 *
 * @param confirmationsToActivate "still there" votes from other users that make a PENDING report ACTIVE
 * @param goneVotesToResolve      "gone" votes that close an ACTIVE obstacle, if they also outnumber
 *                                the "still there" votes
 * @param reportsPerHour          new reports one user may send in an hour (against spam)
 * @param routingMarginKm         obstacles this far around a route's points are loaded for routing
 */
@ConfigurationProperties("veloroute.obstacles")
public record ObstacleProperties(@DefaultValue("2") int confirmationsToActivate,
                                 @DefaultValue("2") int goneVotesToResolve,
                                 @DefaultValue("5") int reportsPerHour,
                                 @DefaultValue("2") double routingMarginKm) {

    public ObstacleProperties {
        if (confirmationsToActivate < 1 || goneVotesToResolve < 1 || reportsPerHour < 1 || routingMarginKm < 0) {
            throw new IllegalArgumentException("Obstacle settings must be positive");
        }
    }
}
