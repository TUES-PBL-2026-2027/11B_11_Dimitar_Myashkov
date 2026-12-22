package bg.veloroute.backend.obstacle;

import bg.veloroute.backend.user.User;
import bg.veloroute.core.obstacle.ObstacleStatus;
import bg.veloroute.core.obstacle.ObstacleType;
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
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.Objects;

/**
 * A user's report of an obstacle (table {@code obstacles}). Named apart from the core's
 * {@link bg.veloroute.core.obstacle.Obstacle}, which is what the router gets for ACTIVE reports.
 *
 * <p>Status changes go through {@link #changeStatus}, which keeps the times the database checks
 * ({@code resolved_at} set exactly when RESOLVED; {@code reviewed_at} whenever a moderator decided).
 */
@Entity
@Table(name = "obstacles")
public class ObstacleReport {

    public static final int MAX_DESCRIPTION = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reported_by")
    private User reportedBy;

    @Column(nullable = false, columnDefinition = "geometry(Point,4326)")
    private Point location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ObstacleType type;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "photo_key", length = 200)
    private String photoKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ObstacleStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected ObstacleReport() {
        // for JPA
    }

    public ObstacleReport(User reportedBy, Point location, ObstacleType type, String description) {
        this.reportedBy = Objects.requireNonNull(reportedBy, "reportedBy");
        this.location = Objects.requireNonNull(location, "location");
        this.type = Objects.requireNonNull(type, "type");
        this.description = description;
        this.status = ObstacleStatus.PENDING;
        this.createdAt = Instant.now();
    }

    /**
     * @param moderator who decided, or null when users' votes decided
     */
    public void changeStatus(ObstacleStatus next, User moderator) {
        Instant now = Instant.now();
        status = Objects.requireNonNull(next, "next");
        resolvedAt = next == ObstacleStatus.RESOLVED ? now : null;
        if (moderator != null) {
            reviewedBy = moderator;
            reviewedAt = now;
        }
    }

    public Long getId() {
        return id;
    }

    public User getReportedBy() {
        return reportedBy;
    }

    public Point getLocation() {
        return location;
    }

    public ObstacleType getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public ObstacleStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
