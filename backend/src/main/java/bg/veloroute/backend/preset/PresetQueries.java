package bg.veloroute.backend.preset;

import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.core.difficulty.Difficulty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The catalogue's read queries and the ratings, in plain SQL: the "near me" filter is PostGIS
 * ({@code ST_DWithin} on geography, served by the GiST index on {@code start_location::geography}).
 */
@Repository
public class PresetQueries {

    /** The {@code near} point as geography (metres). */
    private static final String HERE = "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography";

    private static final String RATING_TOTALS = """
            LEFT JOIN (SELECT preset_route_id, ROUND(AVG(stars), 1) AS average_stars, COUNT(*) AS ratings
                         FROM route_ratings
                        GROUP BY preset_route_id) r ON r.preset_route_id = p.id
            """;

    private final JdbcClient jdbc;

    public PresetQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<PresetDtos.PresetSummary> list(PresetFilter filter) {
        Map<String, Object> params = new HashMap<>();
        boolean near = filter.near() != null;
        StringBuilder sql = new StringBuilder("""
                SELECT p.id, p.name, p.description, p.area, p.profile, p.distance_m, p.ascent_m, p.descent_m,
                       p.max_grade, p.unpaved_share, p.bike_infra_share, p.difficulty, p.difficulty_score,
                       ST_X(p.start_location) AS start_lon, ST_Y(p.start_location) AS start_lat,
                       r.average_stars, COALESCE(r.ratings, 0) AS ratings""");
        if (near) {
            sql.append(",\n       ST_Distance(p.start_location::geography, ").append(HERE).append(") AS from_you_m");
            params.put("lat", filter.near().lat());
            params.put("lon", filter.near().lon());
        }
        sql.append("\n  FROM preset_routes p\n").append(RATING_TOTALS).append(" WHERE TRUE");
        if (!filter.difficulties().isEmpty()) {
            sql.append(" AND p.difficulty IN (:difficulties)");
            params.put("difficulties", filter.difficulties().stream().map(Difficulty::name).sorted().toList());
        }
        if (filter.minKm() != null) {
            sql.append(" AND p.distance_m >= :minM");
            params.put("minM", filter.minKm() * 1000);
        }
        if (filter.maxKm() != null) {
            sql.append(" AND p.distance_m <= :maxM");
            params.put("maxM", filter.maxKm() * 1000);
        }
        if (near) {
            sql.append(" AND ST_DWithin(p.start_location::geography, ").append(HERE).append(", :radiusM)");
            params.put("radiusM", filter.radiusKm() * 1000);
        }
        sql.append(near ? " ORDER BY from_you_m, p.name" : " ORDER BY p.difficulty_score, p.name");
        return jdbc.sql(sql.toString()).params(params).query((rs, row) -> summary(rs, near)).list();
    }

    /** Average stars (null without ratings) and how many there are. */
    public Totals totals(long presetId) {
        return jdbc.sql("""
                        SELECT ROUND(AVG(stars), 1) AS average_stars, COUNT(*) AS ratings
                          FROM route_ratings WHERE preset_route_id = :id""")
                .param("id", presetId)
                .query((rs, row) -> new Totals(nullableDouble(rs, "average_stars"), rs.getInt("ratings")))
                .single();
    }

    public record Totals(Double averageStars, int count) {
    }

    public List<PresetDtos.RatingView> ratings(long presetId) {
        return jdbc.sql("""
                        SELECT u.username, r.stars, r.comment, r.created_at, r.updated_at
                          FROM route_ratings r JOIN users u ON u.id = r.user_id
                         WHERE r.preset_route_id = :id
                         ORDER BY r.updated_at DESC, u.username""")
                .param("id", presetId)
                .query((rs, row) -> rating(rs))
                .list();
    }

    /** Adds the user's rating, or replaces the one they gave before. */
    public PresetDtos.RatingView rate(long userId, long presetId, int stars, String comment) {
        return jdbc.sql("""
                        WITH saved AS (
                            INSERT INTO route_ratings (preset_route_id, user_id, stars, comment)
                            VALUES (:preset, :user, :stars, :comment)
                            ON CONFLICT (preset_route_id, user_id)
                            DO UPDATE SET stars = EXCLUDED.stars, comment = EXCLUDED.comment, updated_at = now()
                            RETURNING user_id, stars, comment, created_at, updated_at)
                        SELECT u.username, s.stars, s.comment, s.created_at, s.updated_at
                          FROM saved s JOIN users u ON u.id = s.user_id""")
                .param("preset", presetId).param("user", userId).param("stars", stars).param("comment", comment)
                .query((rs, row) -> rating(rs))
                .single();
    }

    /** @return whether there was a rating to delete */
    public boolean deleteRating(long userId, long presetId) {
        return jdbc.sql("DELETE FROM route_ratings WHERE preset_route_id = :preset AND user_id = :user")
                .param("preset", presetId).param("user", userId)
                .update() > 0;
    }

    private static PresetDtos.PresetSummary summary(ResultSet rs, boolean near) throws SQLException {
        return new PresetDtos.PresetSummary(rs.getLong("id"), rs.getString("name"), rs.getString("description"),
                rs.getString("area"), BikeType.valueOf(rs.getString("profile")).apiName(),
                rs.getDouble("distance_m"), rs.getDouble("ascent_m"), rs.getDouble("descent_m"),
                rs.getDouble("max_grade"), rs.getDouble("unpaved_share"), rs.getDouble("bike_infra_share"),
                rs.getString("difficulty"), rs.getDouble("difficulty_score"),
                new double[] {rs.getDouble("start_lon"), rs.getDouble("start_lat")},
                nullableDouble(rs, "average_stars"), rs.getInt("ratings"),
                near ? Math.round(rs.getDouble("from_you_m")) * 1.0 : null);
    }

    private static PresetDtos.RatingView rating(ResultSet rs) throws SQLException {
        return new PresetDtos.RatingView(rs.getString("username"), rs.getInt("stars"), rs.getString("comment"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        BigDecimal value = rs.getBigDecimal(column);
        return value == null ? null : value.doubleValue();
    }
}
