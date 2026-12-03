# CLAUDE.md

Guidance for Claude Code when working in this repository.

## What this is

**VeloRoute** – a bicycle router for Sofia that never routes over stairs (`highway=steps`), bike-forbidden ways or user-reported obstacles, plus a catalogue of preset leisure routes rated by difficulty. School PBL project (TUES, 11th grade) graded across four subjects: РС (software dev), ООП (OOP), БД (databases), ВОТ (virtualization/cloud). The design source of truth is the project idea document (`docs/`, Bulgarian) and the README.

**Current stage: 2 – routing core.** `core/` (graph, profiles, A*, difficulty) exists and is tested; the importer, backend and clients do not exist yet. When adding code, follow the structure below rather than inventing a new one.

## Language

- README, code, identifiers, code comments, commit messages: **English**.
- The idea document in `docs/` is in Bulgarian.

## Repository layout

Root `pom.xml` is the Maven parent of all Java modules (Java 25 target, JUnit 6). Package root: `bg.veloroute`.

```
core/       Plain Java library, no frameworks: graph, graph.bin format, profiles, A*, Route, difficulty
backend/    Spring Boot 4 – REST API; depends on core (Spring Boot 3.5 is out of OSS support since June 2026)
importer/   Java batch job: OSM .osm.pbf + DEM → graph.bin; depends on core
web/        React + TypeScript (Vite), MapLibre GL JS, Chart.js
mobile/     React Native (Expo) + MapLibre React Native
infra/      docker-compose.yml, k8s manifests, GitHub Actions workflows
docs/       idea document, diagrams, API description
```

`core` must stay free of Spring and other framework dependencies so both the importer and the backend can use it.

Web and mobile should share the TypeScript API client/types where practical.

## Architecture rules

- **The road graph is not in the database.** The importer builds it from OSM + Copernicus DEM GLO-30, writes `graph.bin` to object storage (MinIO locally, S3 in the cloud), and the API loads it into memory at startup. Don't propose storing or querying the graph via PostGIS.
- PostgreSQL 16 + PostGIS holds only: `users`, `saved_routes`, `preset_routes`, `route_ratings`, `obstacles`, `obstacle_confirmations`. Geometry is `LINESTRING` / `POINT` in WGS 84 (SRID 4326) with GiST indexes. Schema changes go through **Flyway migrations only**; never edit an applied migration.
- The `api` service must stay **stateless** (it runs as multiple replicas). Auth is JWT.
- Layering in `backend`: controllers → services (`RouteService`, `ObstacleService`) → router / repositories.
- Scope starts with **Sofia only** (bbox extract), not all of Bulgaria. Keep the graph compact (primitive arrays rather than an object per edge) once performance matters.

## Routing core (OOP model) – `core/src/main/java/bg/veloroute/core/`

This is the main OOP and algorithm deliverable; keep it clean and well tested.

- `graph/` – `Node`, `Edge` (record + builder; `reversed()` for two-way), `Graph` (immutable, built with `Graph.builder()`; exposes `neighbours(node)` and `nearestNode(lat, lon)` via a spatial grid), `GraphFile` (`graph.bin` read/write). Enums `WayType`, `Surface`, `BikeAccess`, `Barrier` are stored by ordinal in `graph.bin`: append new values only, bump `GraphFile.VERSION` on any reorder.
- `profile/` – `RoutingProfile` interface (`isTraversable`, `edgeCost`, `minCostPerMetre`, `avoiding(obstacles)`) → abstract `BikeProfile` (Template Method; shared hard rules in a `final isTraversable`) → `CityProfile`, `MountainProfile`, `CargoProfile`. New bike types are new subclasses; the algorithm must not change (Strategy, Open/Closed). `ObstacleAwareProfile` is a Decorator.
- `routing/` – `PathFinder` → `BestFirstPathFinder` (shared search) → `AStarPathFinder`, `DijkstraPathFinder` (test reference). `Route` holds edges, stats (`RouteStats`), elevation profile, `toGeoJson()`, `toGpx()`.
- `difficulty/` – `DifficultyCalculator`, `DifficultyWeights` (all weights in one record), `Difficulty`.
- `obstacle/` – `Obstacle.blocks(edge)` (within 15 m, ACTIVE only), `ObstacleType`, `ObstacleStatus`.
- The OSM → graph builder (`GraphBuilder.fromOsm(pbf, dem)`) belongs in `importer/`, not `core/`.
- Use enums, never strings, for these domains.

### Hard rules

- `highway=steps`, `bicycle=no`, `access=private`, `highway=motorway|trunk` and ACTIVE obstacles are **never** traversable, in every profile.
- Edge cost = `length × k_surface × k_infra × k_grade` + a fixed barrier penalty in metres (kerb 30, cycle barrier 20). Starting values: infra cycleway 0.7, park/bike-allowed path 0.85, quiet street 1.0, big boulevard without bike lane 1.6, pushing 3.0; surface (city) asphalt 1.0, sett 1.3, gravel 1.4, dirt 1.8; grade `1 + 0.15 × grade%` uphill, 1.0 downhill.
- A* heuristic = haversine distance × `profile.minCostPerMetre()` (currently 0.7 × cheapest surface factor). If a profile can produce a lower product of multipliers, its `minCostPerMetre()` must go down too, or A* stops returning optimal routes. `BikeProfileTest` checks the bound over every tag combination and `PathFinderTest` compares A* with Dijkstra on random graphs – keep both passing. Edge `lengthM` must be ≥ the straight-line distance between its ends.
- Pushing = `highway=footway` with no bicycle tag, outside a park: cost ×3.0, forbidden in strict mode (`new CityProfile(false)`). The "at most 50 m of pushing" limit from the design is **not implemented yet** – it needs per-way length from the importer.
- Bridges/tunnels (`bridge=yes`, `tunnel=yes`): compute grade from the two end elevations only, never from DEM samples along the way. Smooth DEM elevations to remove noise.

### Difficulty score

```
S = D_km + 1.5 × (ascent_m / 100) + 0.6 × maxGrade% + 8 × P_unpaved − 4 × P_bikeInfra
S < 20 EASY · 20 ≤ S < 45 MEDIUM · S ≥ 45 HARD
```

The PDF's worked examples (16.3, 34.7, 52.8) are unit tests in `DifficultyCalculatorTest`; the PDF rounds the first one (exact value 16.25).

Coefficients are initial values to be calibrated; keep them in configuration or constants in one place, not scattered.

## Testing

- JUnit 5 + Mockito for the router and services; Testcontainers (real PostGIS) for repositories. No H2 stand-ins for spatial queries.
- Router tests should use small hand-built graphs (e.g. a short path with steps vs. a longer detour) rather than a real OSM extract.

## Infrastructure order

Docker Compose on one cloud VM comes **first**. k3s, HPA autoscaling and Terraform are later and optional. Don't add Kubernetes before Compose works. Containers: `frontend` (nginx + React build), `api`, `importer` (weekly CronJob), `db` (PostGIS with a volume), `minio`, `prometheus`, `grafana`. Use Compose profiles so db / storage / monitoring can run separately. CI: GitHub Actions runs tests → builds images → pushes to GHCR → deploys.

## Priorities when scope is tight

Must-have: A→B without stairs, bike profiles, route stats + elevation profile, preset routes with difficulty. Important: accounts, saved routes, ratings, obstacle reports, GPX, moderator panel. Nice-to-have, and the first to drop: mobile GPS navigation, Kubernetes.

## Commands

Use the Maven wrapper from the repo root (no global Maven needed; JDK 25+ required):

```bash
./mvnw test                                  # build and test all Java modules
./mvnw -pl core test                         # only core
./mvnw -pl core test -Dtest=PathFinderTest   # one test class
```

When a new module is created, add its commands here.

## Data attribution

OSM data is ODbL ("© OpenStreetMap contributors") and must be credited on the map. Copernicus DEM also needs its attribution. Never commit `.osm.pbf`, DEM GeoTIFFs or `graph.bin`; they belong in object storage and `.gitignore`.
