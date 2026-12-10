package bg.veloroute.core.obstacle;

/** Life cycle of an obstacle report. Only {@link #ACTIVE} obstacles affect routing. */
public enum ObstacleStatus {
    /** Reported, waiting for a moderator or enough confirmations. */
    PENDING,
    /** Confirmed; the router avoids it. */
    ACTIVE,
    /** Confirmed gone. */
    RESOLVED
}
