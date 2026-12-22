-- VeloRoute database schema (PostgreSQL 16 + PostGIS 3)
--
-- Draft of the first Flyway migration (backend/src/main/resources/db/migration/V1__init.sql,
-- stage 3). Described in docs/database.md. The road graph is NOT stored here: it lives in
-- graph.bin and in memory.
--
-- Conventions:
--   * surrogate keys: BIGINT GENERATED ALWAYS AS IDENTITY (the SQL-standard form of BIGSERIAL);
--   * enums: VARCHAR + CHECK with the Java enum names (JPA @Enumerated(EnumType.STRING));
--   * geometry: WGS 84 (SRID 4326), lon/lat order, GiST index on every geometry column;
--   * lengths and heights in metres, shares as fractions 0..1, times as TIMESTAMPTZ.

CREATE EXTENSION IF NOT EXISTS postgis;

-- ---------------------------------------------------------------------------------------------
-- Users. Username and e-mail are unique regardless of letter case.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username      VARCHAR(32)  NOT NULL CHECK (username ~ '^[A-Za-z0-9_.-]{3,32}$'),
    email         VARCHAR(254) NOT NULL CHECK (email LIKE '%_@_%'),
    password_hash VARCHAR(100) NOT NULL,                       -- BCrypt, never the password
    role          VARCHAR(16)  NOT NULL DEFAULT 'USER' CHECK (role IN ('USER', 'MODERATOR')),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX users_username_uq ON users (lower(username));
CREATE UNIQUE INDEX users_email_uq    ON users (lower(email));

-- ---------------------------------------------------------------------------------------------
-- Routes a user saved: a plain A→B route or a trip of a chosen length.
-- Trip settings are all set (a trip) or all empty (a plain route); the stop only for a round trip.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE saved_routes (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name          VARCHAR(100) NOT NULL CHECK (length(trim(name)) > 0),
    geometry      geometry(LineString, 4326) NOT NULL,
    profile       VARCHAR(16)  NOT NULL CHECK (profile IN ('CITY', 'MOUNTAIN', 'CARGO')),
    allow_pushing BOOLEAN      NOT NULL DEFAULT TRUE,
    trip_mode     VARCHAR(16)  CHECK (trip_mode IN ('A_TO_B', 'ROUND_TRIP', 'LOOP')),
    target_km     NUMERIC(5, 1) CHECK (target_km > 0 AND target_km <= 300),
    hilliness     VARCHAR(16)  CHECK (hilliness IN ('FLAT', 'SOME_HILLS', 'HILLY')),
    stop_location geometry(Point, 4326),
    distance_m    NUMERIC(8, 1) NOT NULL CHECK (distance_m >= 0),
    ascent_m      NUMERIC(6, 1) NOT NULL CHECK (ascent_m >= 0),
    descent_m     NUMERIC(6, 1) NOT NULL CHECK (descent_m >= 0),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT saved_routes_trip_complete
        CHECK ((trip_mode IS NULL) = (target_km IS NULL) AND (trip_mode IS NULL) = (hilliness IS NULL)),
    CONSTRAINT saved_routes_stop_only_on_round_trip
        CHECK ((stop_location IS NOT NULL) = (trip_mode IS NOT DISTINCT FROM 'ROUND_TRIP'))
);
CREATE INDEX saved_routes_user_idx     ON saved_routes (user_id, created_at DESC);
CREATE INDEX saved_routes_geometry_gix ON saved_routes USING gist (geometry);

-- ---------------------------------------------------------------------------------------------
-- Preset leisure routes. The line is routed through the waypoints (preset_route_waypoints) and
-- recomputed after each graph import; the stats and difficulty are the router's results for it.
-- ---------------------------------------------------------------------------------------------
CREATE TABLE preset_routes (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name             VARCHAR(120) NOT NULL UNIQUE,
    description      TEXT,
    area             VARCHAR(80),                               -- e.g. 'Витоша', 'Център'
    profile          VARCHAR(16)  NOT NULL DEFAULT 'CITY' CHECK (profile IN ('CITY', 'MOUNTAIN', 'CARGO')),
    geometry         geometry(LineString, 4326) NOT NULL,
    start_location   geometry(Point, 4326) GENERATED ALWAYS AS (ST_StartPoint(geometry)) STORED,
    distance_m       NUMERIC(8, 1) NOT NULL CHECK (distance_m > 0),
    ascent_m         NUMERIC(6, 1) NOT NULL CHECK (ascent_m >= 0),
    descent_m        NUMERIC(6, 1) NOT NULL CHECK (descent_m >= 0),
    max_grade        NUMERIC(4, 1) NOT NULL CHECK (max_grade >= 0),        -- percent
    unpaved_share    NUMERIC(4, 3) NOT NULL CHECK (unpaved_share BETWEEN 0 AND 1),
    bike_infra_share NUMERIC(4, 3) NOT NULL CHECK (bike_infra_share BETWEEN 0 AND 1),
    difficulty_score NUMERIC(5, 1) NOT NULL,
    difficulty       VARCHAR(8)   NOT NULL CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    created_by       BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX preset_routes_filter_idx   ON preset_routes (difficulty, distance_m);
CREATE INDEX preset_routes_geometry_gix ON preset_routes USING gist (geometry);
-- "near me" is measured in metres, so the start point is indexed as geography
CREATE INDEX preset_routes_start_gix    ON preset_routes USING gist ((start_location::geography));

-- Ordered points a preset route passes through (start, via points, end).
CREATE TABLE preset_route_waypoints (
    preset_route_id BIGINT   NOT NULL REFERENCES preset_routes (id) ON DELETE CASCADE,
    seq             SMALLINT NOT NULL CHECK (seq >= 0),
    location        geometry(Point, 4326) NOT NULL,
    PRIMARY KEY (preset_route_id, seq)
);

-- ---------------------------------------------------------------------------------------------
-- Ratings of preset routes: at most one per user and route (edited, not added again).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE route_ratings (
    preset_route_id BIGINT      NOT NULL REFERENCES preset_routes (id) ON DELETE CASCADE,
    user_id         BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    stars           SMALLINT    NOT NULL CHECK (stars BETWEEN 1 AND 5),
    comment         TEXT        CHECK (length(comment) <= 2000),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (preset_route_id, user_id)
);
CREATE INDEX route_ratings_user_idx ON route_ratings (user_id);

-- ---------------------------------------------------------------------------------------------
-- Obstacles reported by users. Only ACTIVE ones are avoided by the router.
-- The photo is an object in MinIO / S3; the row keeps its key, not a public URL.
-- A report survives the deletion of the user who made or reviewed it (FK set to NULL).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE obstacles (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reported_by BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    location    geometry(Point, 4326) NOT NULL,
    type        VARCHAR(16)  NOT NULL
                CHECK (type IN ('STAIRS', 'CONSTRUCTION', 'CLOSED_PATH', 'HIGH_KERB', 'OTHER')),
    description TEXT         CHECK (length(description) <= 1000),
    photo_key   VARCHAR(200),
    status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'RESOLVED')),
    reviewed_by BIGINT       REFERENCES users (id) ON DELETE SET NULL,  -- moderator who decided
    reviewed_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ,
    CONSTRAINT obstacles_resolved_has_time CHECK ((status = 'RESOLVED') = (resolved_at IS NOT NULL)),
    CONSTRAINT obstacles_reviewer_has_time CHECK (reviewed_by IS NULL OR reviewed_at IS NOT NULL),
    CONSTRAINT obstacles_times_in_order    CHECK (resolved_at >= created_at AND reviewed_at >= created_at)
);
CREATE INDEX obstacles_location_gix ON obstacles USING gist (location);
CREATE INDEX obstacles_active_gix   ON obstacles USING gist (location) WHERE status = 'ACTIVE';
CREATE INDEX obstacles_queue_idx    ON obstacles (status, created_at);

-- Users confirming that an obstacle is still there (or gone). M:N between users and obstacles.
CREATE TABLE obstacle_confirmations (
    obstacle_id BIGINT      NOT NULL REFERENCES obstacles (id) ON DELETE CASCADE,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    still_there BOOLEAN     NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (obstacle_id, user_id)
);
CREATE INDEX obstacle_confirmations_user_idx ON obstacle_confirmations (user_id);
