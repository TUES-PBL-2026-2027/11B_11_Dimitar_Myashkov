package bg.veloroute.backend.preset;

import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.core.difficulty.Difficulty;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.ListIndexJdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A preset route of the catalogue (table {@code preset_routes}) with its waypoints
 * ({@code preset_route_waypoints}, in order). The line and the numbers are computed from the waypoints
 * by {@link PresetSync}; {@code start_location} is a column the database generates from the line.
 */
@Entity
@Table(name = "preset_routes")
public class PresetRoute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = PresetDefinition.MAX_NAME)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    @Column(length = PresetDefinition.MAX_AREA)
    private String area;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BikeType profile;

    @Column(nullable = false, columnDefinition = "geometry(LineString,4326)")
    private LineString geometry;

    @Column(name = "distance_m", nullable = false, precision = 8, scale = 1)
    private BigDecimal distanceM;

    @Column(name = "ascent_m", nullable = false, precision = 6, scale = 1)
    private BigDecimal ascentM;

    @Column(name = "descent_m", nullable = false, precision = 6, scale = 1)
    private BigDecimal descentM;

    @Column(name = "max_grade", nullable = false, precision = 4, scale = 1)
    private BigDecimal maxGrade;

    @Column(name = "unpaved_share", nullable = false, precision = 4, scale = 3)
    private BigDecimal unpavedShare;

    @Column(name = "bike_infra_share", nullable = false, precision = 4, scale = 3)
    private BigDecimal bikeInfraShare;

    @Column(name = "difficulty_score", nullable = false, precision = 5, scale = 1)
    private BigDecimal difficultyScore;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Difficulty difficulty;

    @ElementCollection
    @CollectionTable(name = "preset_route_waypoints", joinColumns = @JoinColumn(name = "preset_route_id"))
    @OrderColumn(name = "seq")
    @ListIndexJdbcTypeCode(SqlTypes.SMALLINT) // as in the schema (at most 50 waypoints)
    @Column(name = "location", nullable = false, columnDefinition = "geometry(Point,4326)")
    private List<Point> waypoints = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PresetRoute() {
        // for JPA
    }

    public PresetRoute(String name) {
        this.name = Objects.requireNonNull(name, "name");
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** Everything but the name, as computed from the preset's definition. */
    public void update(String description, String area, BikeType profile, LineString geometry, List<Point> waypoints,
                       Numbers numbers) {
        this.description = description;
        this.area = area;
        this.profile = Objects.requireNonNull(profile, "profile");
        this.geometry = Objects.requireNonNull(geometry, "geometry");
        this.waypoints.clear();
        this.waypoints.addAll(waypoints);
        this.distanceM = numbers.distanceM();
        this.ascentM = numbers.ascentM();
        this.descentM = numbers.descentM();
        this.maxGrade = numbers.maxGrade();
        this.unpavedShare = numbers.unpavedShare();
        this.bikeInfraShare = numbers.bikeInfraShare();
        this.difficultyScore = numbers.difficultyScore();
        this.difficulty = Objects.requireNonNull(numbers.difficulty(), "difficulty");
        this.updatedAt = Instant.now();
    }

    /** The statistics stored for filtering and listing, rounded as the columns are. */
    public record Numbers(BigDecimal distanceM, BigDecimal ascentM, BigDecimal descentM, BigDecimal maxGrade,
                          BigDecimal unpavedShare, BigDecimal bikeInfraShare, BigDecimal difficultyScore,
                          Difficulty difficulty) {
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getArea() {
        return area;
    }

    public BikeType getProfile() {
        return profile;
    }

    public LineString getGeometry() {
        return geometry;
    }

    public List<Point> getWaypoints() {
        return List.copyOf(waypoints);
    }

    public BigDecimal getDistanceM() {
        return distanceM;
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
