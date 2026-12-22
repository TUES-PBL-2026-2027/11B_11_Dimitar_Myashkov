package bg.veloroute.backend.saved;

import bg.veloroute.backend.routing.BikeType;
import bg.veloroute.backend.routing.TripMode;
import bg.veloroute.backend.user.User;
import bg.veloroute.core.routing.Hilliness;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * A route or trip a user saved (table {@code saved_routes}). Trip settings are either all set or all
 * empty, and the stop is set only for a round trip; the database checks both.
 */
@Entity
@Table(name = "saved_routes")
public class SavedRoute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, columnDefinition = "geometry(LineString,4326)")
    private LineString geometry;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BikeType profile;

    @Column(name = "allow_pushing", nullable = false)
    private boolean allowPushing;

    @Enumerated(EnumType.STRING)
    @Column(name = "trip_mode", length = 16)
    private TripMode tripMode;

    @Column(name = "target_km", precision = 5, scale = 1)
    private BigDecimal targetKm;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Hilliness hilliness;

    @Column(name = "stop_location", columnDefinition = "geometry(Point,4326)")
    private Point stopLocation;

    @Column(name = "distance_m", nullable = false, precision = 8, scale = 1)
    private BigDecimal distanceM;

    @Column(name = "ascent_m", nullable = false, precision = 6, scale = 1)
    private BigDecimal ascentM;

    @Column(name = "descent_m", nullable = false, precision = 6, scale = 1)
    private BigDecimal descentM;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SavedRoute() {
        // for JPA
    }

    /** A plain A→B route. */
    public SavedRoute(User user, String name, LineString geometry, BikeType profile, boolean allowPushing,
                      BigDecimal distanceM, BigDecimal ascentM, BigDecimal descentM) {
        this.user = Objects.requireNonNull(user, "user");
        this.name = Objects.requireNonNull(name, "name");
        this.geometry = Objects.requireNonNull(geometry, "geometry");
        this.profile = Objects.requireNonNull(profile, "profile");
        this.allowPushing = allowPushing;
        this.distanceM = Objects.requireNonNull(distanceM, "distanceM");
        this.ascentM = Objects.requireNonNull(ascentM, "ascentM");
        this.descentM = Objects.requireNonNull(descentM, "descentM");
        this.createdAt = Instant.now();
    }

    /** Marks this as a trip of a chosen length; {@code stop} only for {@link TripMode#ROUND_TRIP}. */
    public SavedRoute asTrip(TripMode mode, BigDecimal targetKm, Hilliness hilliness, Point stop) {
        this.tripMode = Objects.requireNonNull(mode, "mode");
        this.targetKm = Objects.requireNonNull(targetKm, "targetKm");
        this.hilliness = Objects.requireNonNull(hilliness, "hilliness");
        this.stopLocation = stop;
        return this;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public String getName() {
        return name;
    }

    public LineString getGeometry() {
        return geometry;
    }

    public BikeType getProfile() {
        return profile;
    }

    public boolean isAllowPushing() {
        return allowPushing;
    }

    public TripMode getTripMode() {
        return tripMode;
    }

    public BigDecimal getTargetKm() {
        return targetKm;
    }

    public Hilliness getHilliness() {
        return hilliness;
    }

    public Point getStopLocation() {
        return stopLocation;
    }

    public BigDecimal getDistanceM() {
        return distanceM;
    }

    public BigDecimal getAscentM() {
        return ascentM;
    }

    public BigDecimal getDescentM() {
        return descentM;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
