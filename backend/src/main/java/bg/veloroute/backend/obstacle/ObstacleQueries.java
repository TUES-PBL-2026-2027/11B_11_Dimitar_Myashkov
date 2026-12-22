package bg.veloroute.backend.obstacle;

import bg.veloroute.backend.routing.ActiveObstacles;
import bg.veloroute.backend.routing.LatLon;
import bg.veloroute.core.obstacle.Obstacle;
import bg.veloroute.core.obstacle.ObstacleStatus;
import bg.veloroute.core.obstacle.ObstacleType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Obstacle reads and votes in plain SQL. A box is {@code &&} against {@code ST_MakeEnvelope}, which the
 * GiST indexes serve; the router's query uses the partial index on ACTIVE obstacles only.
 */
@Repository
public class ObstacleQueries implements ActiveObstacles {

    /** At most this many reports in one map view. */
    static final int MAX_IN_BOX = 500;

    private static final double M_PER_DEGREE = 111_320;

    private static final String VIEW = """
            SELECT o.id, o.type, o.status, ST_X(o.location) AS lon, ST_Y(o.location) AS lat, o.description,
                   o.created_at, u.username AS reported_by,
                   COUNT(c.user_id) FILTER (WHERE c.still_there)     AS still_there,
                   COUNT(c.user_id) FILTER (WHERE NOT c.still_there) AS gone
              FROM obstacles o
              LEFT JOIN obstacle_confirmations c ON c.obstacle_id = o.id
              LEFT JOIN users u ON u.id = o.reported_by
            """;

    private final JdbcClient jdbc;
    private final ObstacleProperties properties;

    public ObstacleQueries(JdbcClient jdbc, ObstacleProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** Reports with these statuses inside the box, newest first. */
    public List<ObstacleDtos.ObstacleView> inBox(Box box, Set<ObstacleStatus> statuses) {
        return jdbc.sql(VIEW + """
                         WHERE o.status IN (:statuses)
                           AND o.location && ST_MakeEnvelope(:west, :south, :east, :north, 4326)
                         GROUP BY o.id, u.username
                         ORDER BY o.created_at DESC
                         LIMIT :max""")
                .param("statuses", statuses.stream().map(Enum::name).sorted().toList())
                .param("west", box.west()).param("south", box.south())
                .param("east", box.east()).param("north", box.north())
                .param("max", MAX_IN_BOX)
                .query((rs, row) -> view(rs, false))
                .list();
    }

    public Optional<ObstacleDtos.ObstacleView> view(long id) {
        return jdbc.sql(VIEW + " WHERE o.id = :id GROUP BY o.id, u.username")
                .param("id", id)
                .query((rs, row) -> view(rs, false))
                .optional();
    }

    /** The moderator's queue: PENDING reports, oldest first, with who reported them. */
    public List<ObstacleDtos.ObstacleView> queue() {
        return jdbc.sql(VIEW + " WHERE o.status = 'PENDING' GROUP BY o.id, u.username ORDER BY o.created_at")
                .query((rs, row) -> view(rs, true))
                .list();
    }

    @Override
    public List<Obstacle> around(List<LatLon> points, double extraM) {
        if (points.isEmpty()) {
            return List.of();
        }
        Box box = Box.around(points, properties.routingMarginKm() * 1000 + extraM);
        return jdbc.sql("""
                        SELECT ST_Y(location) AS lat, ST_X(location) AS lon, type
                          FROM obstacles
                         WHERE status = 'ACTIVE'
                           AND location && ST_MakeEnvelope(:west, :south, :east, :north, 4326)""")
                .param("west", box.west()).param("south", box.south())
                .param("east", box.east()).param("north", box.north())
                .query((rs, row) -> new Obstacle(rs.getDouble("lat"), rs.getDouble("lon"),
                        ObstacleType.valueOf(rs.getString("type")), ObstacleStatus.ACTIVE))
                .list();
    }

    /** Adds the user's vote, or changes the one they gave before. */
    public void vote(long obstacleId, long userId, boolean stillThere) {
        jdbc.sql("""
                        INSERT INTO obstacle_confirmations (obstacle_id, user_id, still_there)
                        VALUES (:obstacle, :user, :stillThere)
                        ON CONFLICT (obstacle_id, user_id)
                        DO UPDATE SET still_there = EXCLUDED.still_there, created_at = now()""")
                .param("obstacle", obstacleId).param("user", userId).param("stillThere", stillThere)
                .update();
    }

    public Votes votes(long obstacleId) {
        return jdbc.sql("""
                        SELECT COUNT(*) FILTER (WHERE still_there)     AS still_there,
                               COUNT(*) FILTER (WHERE NOT still_there) AS gone
                          FROM obstacle_confirmations WHERE obstacle_id = :id""")
                .param("id", obstacleId)
                .query((rs, row) -> new Votes(rs.getInt("still_there"), rs.getInt("gone")))
                .single();
    }

    public record Votes(int stillThere, int gone) {
    }

    public int reportsSince(long userId, Instant since) {
        return jdbc.sql("SELECT COUNT(*) FROM obstacles WHERE reported_by = :user AND created_at >= :since")
                .param("user", userId).param("since", java.sql.Timestamp.from(since))
                .query(Integer.class).single();
    }

    /** A box in WGS 84 degrees. */
    public record Box(double west, double south, double east, double north) {

        public Box {
            if (!(west < east && south < north)) {
                throw new IllegalArgumentException("A box needs west < east and south < north");
            }
            if (west < -180 || east > 180 || south < -90 || north > 90) {
                throw new IllegalArgumentException("Box out of range");
            }
        }

        /** {@code west,south,east,north}, as in GeoJSON and MapLibre's bounds. */
        public static Box parse(String text) {
            String[] parts = text.split(",");
            if (parts.length != 4) {
                throw new IllegalArgumentException("Expected 'west,south,east,north', got '" + text + "'");
            }
            try {
                return new Box(Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim()),
                        Double.parseDouble(parts[2].trim()), Double.parseDouble(parts[3].trim()));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Expected 'west,south,east,north', got '" + text + "'");
            }
        }

        /** The smallest box holding the points, grown by {@code marginM} metres on every side. */
        static Box around(List<LatLon> points, double marginM) {
            double south = 90, north = -90, west = 180, east = -180;
            for (LatLon p : points) {
                south = Math.min(south, p.lat());
                north = Math.max(north, p.lat());
                west = Math.min(west, p.lon());
                east = Math.max(east, p.lon());
            }
            marginM = Math.max(marginM, 1); // a box around one point must not be empty
            double dLat = marginM / M_PER_DEGREE;
            double dLon = marginM / (M_PER_DEGREE * Math.cos(Math.toRadians(Math.max(Math.abs(south), Math.abs(north)))));
            return new Box(Math.max(-180, west - dLon), Math.max(-90, south - dLat),
                    Math.min(180, east + dLon), Math.min(90, north + dLat));
        }
    }

    private static ObstacleDtos.ObstacleView view(ResultSet rs, boolean withReporter) throws SQLException {
        return new ObstacleDtos.ObstacleView(rs.getLong("id"), ObstacleType.valueOf(rs.getString("type")),
                ObstacleStatus.valueOf(rs.getString("status")), rs.getDouble("lat"), rs.getDouble("lon"),
                rs.getString("description"), rs.getTimestamp("created_at").toInstant(),
                rs.getInt("still_there"), rs.getInt("gone"), withReporter ? rs.getString("reported_by") : null);
    }
}
