package bg.veloroute.backend.obstacle;

import bg.veloroute.core.obstacle.ObstacleStatus;
import org.junit.jupiter.api.Test;

import static bg.veloroute.core.obstacle.ObstacleStatus.ACTIVE;
import static bg.veloroute.core.obstacle.ObstacleStatus.PENDING;
import static bg.veloroute.core.obstacle.ObstacleStatus.RESOLVED;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ObstacleVoteRuleTest {

    private static final ObstacleProperties TWO_AND_TWO = new ObstacleProperties(2, 2, 5, 2);

    private static ObstacleStatus after(ObstacleStatus current, int stillThere, int gone) {
        return ObstacleService.statusAfterVotes(current, new ObstacleQueries.Votes(stillThere, gone), TWO_AND_TWO);
    }

    @Test
    void twoConfirmationsMakeAReportActive() {
        assertEquals(PENDING, after(PENDING, 1, 0));
        assertEquals(ACTIVE, after(PENDING, 2, 0));
        assertEquals(ACTIVE, after(PENDING, 2, 1));
    }

    @Test
    void goneVotesMustReachTheThresholdAndOutnumberTheOthers() {
        assertEquals(ACTIVE, after(ACTIVE, 0, 1));
        assertEquals(RESOLVED, after(ACTIVE, 0, 2));
        assertEquals(ACTIVE, after(ACTIVE, 2, 2));
        assertEquals(RESOLVED, after(ACTIVE, 2, 3));
    }

    @Test
    void aReportNobodySeesIsDismissedBeforeItGetsActive() {
        assertEquals(RESOLVED, after(PENDING, 0, 2));
        assertEquals(PENDING, after(PENDING, 1, 1));
    }

    @Test
    void votesNeverReopenAResolvedObstacle() {
        assertEquals(RESOLVED, after(RESOLVED, 5, 0));
    }
}
