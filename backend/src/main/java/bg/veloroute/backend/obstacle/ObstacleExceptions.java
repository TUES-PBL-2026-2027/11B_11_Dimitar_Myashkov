package bg.veloroute.backend.obstacle;

/** Why an obstacle request was refused; each maps to its own HTTP status in the API. */
public final class ObstacleExceptions {

    private ObstacleExceptions() {
    }

    /** 404 */
    public static class NotFound extends RuntimeException {
        public NotFound(long id) {
            super("There is no obstacle report " + id + ".");
        }
    }

    /** 429: more reports in the last hour than allowed. */
    public static class TooManyReports extends RuntimeException {
        public TooManyReports(int perHour) {
            super("At most " + perHour + " reports an hour; please try again later.");
        }
    }

    /** 409: the request does not fit the report's state, e.g. voting on your own report. */
    public static class Conflict extends RuntimeException {
        public Conflict(String message) {
            super(message);
        }
    }

    /** 403: only moderators may review reports. */
    public static class NotModerator extends RuntimeException {
        public NotModerator() {
            super("Only moderators may approve or close reports.");
        }
    }
}
