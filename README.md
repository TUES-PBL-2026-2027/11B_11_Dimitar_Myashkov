# VeloRoute

**A web and mobile app for bicycle routes with no stairs and no impassable sections.**

VeloRoute finds a route from A to B in Sofia that uses the paths between apartment blocks, park alleys and bike lanes, but **never** goes over stairs, roads closed to bicycles or reported obstacles. Its core is a custom A* router written in Java, running on a graph built from OpenStreetMap and a digital elevation model.

> School project for РС, ООП, БД and ВОТ · class 11 B, No. 11 · TUES at TU – Sofia · Dimitar Myashkov
>
> **Status:** the routing core, importer, REST API, database, web client, preset catalogue and obstacle reports work and are tested; CI builds on every push. Next: deployment to a local Kubernetes cluster, then the mobile app.

---

## Why

Google Maps has no bicycle mode in Bulgaria, which leaves two bad options:

- **Driving** skips the paths between blocks and through parks, and often sends you along busy boulevards.
- **Walking** gives the shortest path, but it may include stairs, underpasses with stairs only, high kerbs or sand.

VeloRoute uses every way you can ride on and excludes every way you can't.

## Features

| Feature | Priority |
|---|---|
| A→B route without stairs (pick points on the map or search by address) | Must-have |
| Trips of a chosen length: A→B but longer, home → shop → home, or a loop from home; flat / some hills / hilly; never the same street twice | Important |
| Bike profiles: city, mountain, cargo / trailer; "allow short pushing" option (up to 50 m) | Must-have |
| Route stats and elevation profile: distance, ascent/descent, max grade, time, % on bike infrastructure | Must-have |
| Preset routes with automatically calculated difficulty (easy / medium / hard) and filters | Must-have |
| Accounts and saved routes | Important |
| Ratings (1–5 stars) and comments on preset routes | Important |
| Obstacle reports (with optional photo) and confirmations by other users | Important |
| GPX export | Important |
| Moderator panel | Important |
| GPS navigation in the mobile app, with rerouting when you leave the route | Nice-to-have |

## How it works

1. The **importer** reads the OpenStreetMap extract (`.osm.pbf`) and the elevation data (FABDEM, a bare-earth version of Copernicus DEM GLO-30 with buildings and trees removed) and builds a graph. Nodes are junctions and points along ways; edges are the segments between them, with length, way type, surface, bicycle access and grade. The graph is saved to a file (`graph.bin`).
2. The **server** loads the graph into memory at startup.
3. Each request is answered with **A\***. Every bike profile decides which edges are passable and what they cost:

```
cost(edge) = length × k_surface × k_infrastructure × k_grade
```

| OSM tag | Treatment |
|---|---|
| `highway=steps` | Forbidden |
| `bicycle=no`, `access=private`, `highway=motorway/trunk` | Forbidden |
| `highway=cycleway`, `bicycle=designated`, `cycleway=lane/track` | Strongly preferred (×0.7) |
| `footway/path` with `bicycle=yes`, park alleys | Preferred (×0.85) |
| `highway=footway` with no bicycle info | Pushing (×3.0), at most 50 m in one go; forbidden in strict mode |
| Active user-reported obstacle | Forbidden |

**Difficulty** of a route:

```
S = D + 1.5 × (H / 100) + 0.6 × G + 8 × P_unpaved − 4 × P_bike
S < 20 → easy · 20 ≤ S < 45 → medium · S ≥ 45 → hard
```

D is distance in km, H is total ascent in m, G is max grade in %, and the P values are shares from 0 to 1. The coefficients are starting values and will be calibrated against real rides.

## Architecture

```mermaid
flowchart LR
    subgraph Clients
        WEB[Web app<br/>React + MapLibre]
        MOB[Mobile app<br/>React Native]
    end
    subgraph Server["Server (Java 25 + Spring Boot)"]
        API[REST API<br/>JWT, validation]
        SVC[Obstacles, ratings,<br/>saved routes]
        ROUTER[A* router<br/>bike profiles]
        GRAPH[(In-memory graph)]
    end
    DB[(PostgreSQL + PostGIS)]
    S3[(Object storage<br/>.osm.pbf, DEM, graph.bin)]
    IMP[Importer<br/>weekly]
    OSM[OpenStreetMap + elevation]

    WEB -- HTTPS / JSON --> API
    MOB -- HTTPS / JSON --> API
    API --> SVC --> DB
    API --> ROUTER --> GRAPH
    OSM --> IMP --> S3 -- loaded at startup --> GRAPH
```

The road network is **not** stored in the database: it is large, only changes on a new import, and has to be traversed very fast. PostgreSQL stores users, routes, ratings and obstacles.

## Tech stack

| Part | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4 (Web, Security, Data JPA), Maven |
| Router | Custom implementation: graph, A\*, profiles |
| OSM / elevation | osmpbf, FABDEM (own GeoTIFF reader) |
| Database | PostgreSQL 16 + PostGIS, Spring Data JPA, Flyway (Hibernate Spatial once geometry is mapped) |
| API description | springdoc-openapi (`/swagger-ui.html`) |
| Web client | React + TypeScript, Vite, MapLibre GL JS, Chart.js |
| Mobile client | React Native (Expo) + MapLibre React Native |
| Base map | OpenStreetMap vector tiles (OpenFreeMap) |
| Infrastructure | Docker, Docker Compose, Kubernetes (k3d), RustFS / S3 |
| CI/CD | GitHub Actions, GitHub Container Registry |
| Tests | JUnit 6, Mockito, Testcontainers |
| Monitoring | Spring Boot Actuator, Micrometer, Prometheus, Grafana |

## Repository layout

```
core/       routing core in plain Java: graph, bike profiles, A*, difficulty
backend/    Spring Boot API (Java)
importer/   OSM and elevation import, graph building
web/        React + TypeScript client
mobile/     React Native client
infra/      docker-compose.yml, Kubernetes manifests, GitHub Actions
docs/       idea document, diagrams, API description
```

## Getting started

Requirements: JDK 25 or newer. Maven is not needed – the repository includes the Maven wrapper.

```bash
# build, run all tests and package the importer
./mvnw package

# download the map data (once; kept out of git)
mkdir -p data && cd data
curl -LO https://download.geofabrik.de/europe/bulgaria-latest.osm.pbf          # 180 MB
# elevation: FABDEM comes as a 2.1 GB zip for a 10°×10° area; keep only the Sofia tile (27 MB)
curl -LO https://data.bris.ac.uk/datasets/s5hqmjcdj8yo2ibzi9b4ew3sn/N40E020-N50E030_FABDEM_V1-2.zip
unzip -j N40E020-N50E030_FABDEM_V1-2.zip N42E023_FABDEM_V1-2.tif && rm N40E020-N50E030_FABDEM_V1-2.zip
cd ..

# build the Sofia road graph (~25 s)
java -jar importer/target/veloroute-importer.jar build --osm data/bulgaria-latest.osm.pbf \
    --dem data/N42E023_FABDEM_V1-2.tif --out data/graph.bin

# find a route: prints its statistics and writes route.geojson (view it on https://geojson.io)
java -jar importer/target/veloroute-importer.jar route --graph data/graph.bin \
    --from 42.6977,23.3219 --to 42.6680,23.3060 --profile city
```

Options for `route`: `--profile city|mountain|cargo`, `--strict` (never push the bike on footways), `--gpx route.gpx`.

To plan a longer ride, give the distance in km; `--to` rides from A to B, `--stop` goes to the stop and back, neither makes a loop:

```bash
java -jar importer/target/veloroute-importer.jar trip --graph data/graph.bin \
    --from 42.6977,23.3219 --km 10 --hills flat        # writes trip-1.geojson … trip-3.geojson
```

After each import, check that routing around every flight of stairs works:

```bash
java -jar importer/target/veloroute-importer.jar check-stairs --graph data/graph.bin
```

It fails (exit code 4) if any route uses stairs, and lists long detours and stairs that are the only way into an area, with a `stairs-report.geojson` to inspect on geojson.io.

### Backend (REST API)

Needs Docker for the database. Choose local passwords first: copy `infra/.env.example` to `infra/.env` and fill it in.

```bash
# everything in Docker: database, object storage (graph.bin), API on http://localhost:8080,
# web client on http://localhost:3000
docker compose -f infra/docker-compose.yml up -d --build
curl "http://localhost:8080/api/route?from=42.6977,23.3219&to=42.6680,23.3060"

# or: only the database in Docker, the API from the repository (profile "local": reads
# infra/.env for the passwords and data/graph.bin for the map)
docker compose -f infra/docker-compose.yml up -d db
./mvnw package -DskipTests && java -jar backend/target/veloroute-backend.jar

# rebuild graph.bin inside Docker from data/ and store it, then reload the API
docker compose -f infra/docker-compose.yml --profile import run --rm graph-upload
docker compose -f infra/docker-compose.yml up -d --force-recreate graph-fetch api
```

The API description (OpenAPI) is at `http://localhost:8080/swagger-ui.html`. The API is ready (`/actuator/health/readiness`) once the road graph is in memory, about 10 s after start.

**Preset routes** (the ones shipped now are samples) are written by hand as waypoints in [`backend/src/main/resources/presets.json`](backend/src/main/resources/presets.json) (another file: `VELOROUTE_PRESETS_SOURCE=file:/path/presets.json`):

```json
{"name": "Южен парк – Борисова градина", "area": "Център", "profile": "city",
 "description": "…", "waypoints": ["42.6700,23.3060", "42.6850,23.3190", "42.6870,23.3370"]}
```

Every time the API loads a road graph it routes each preset through its waypoints (a loop ends where it starts) and stores the line, statistics and difficulty. A preset that cannot be routed is reported in the log and keeps its old version; a preset removed from the file stays in the database with its ratings until deleted by hand.

### Kubernetes (local cluster)

Needs Docker, [k3d](https://k3d.io), `kubectl`, `infra/.env` with your own passwords and `data/graph.bin`.

```bash
infra/k8s-up.sh               # cluster, Secret, images, deploy: http://localhost:8081
infra/k8s-deploy.sh local     # after a code change: rebuild and roll out without downtime
kubectl -n veloroute get pods
```

The manifests are in [`infra/k8s/`](infra/k8s): PostGIS as a StatefulSet on a PersistentVolume, RustFS object storage, two replicas each of the API and the web client, an Ingress, a ConfigMap, and a Secret that the script creates from `infra/.env` (it is never committed).

### Web client

Needs Node.js 22. The development server passes `/api` on to the API on port 8080 (Docker or `java -jar`):

```bash
cd web
npm install
npm run dev        # http://localhost:5173
npm test           # unit tests (Vitest)
npm run build      # type check + production build in web/dist
```

Click the map for the start and the end; the route, its statistics, the elevation profile and a GPX download appear on the left. The second tab plans a ride of a chosen length (A→B, there and back via a stop, or a loop) with up to three alternatives to pick from. The catalogue tab lists preset routes (filters: difficulty, length, near me) with their elevation profile and riders' ratings. With an account any route or ride can be saved, shown again on the map, downloaded as GPX or deleted. Reported obstacles appear on the map (red: confirmed, routes go around them; amber: waiting for confirmation); signed-in riders report new ones by clicking the map and vote on others' reports ("still there" / "gone"), and moderators approve or reject reports in their queue. The interface is in Bulgarian, with English as a second language.

## REST API (main endpoints)

| Endpoint | Action |
|---|---|
| `GET /api/route?from=&to=&profile=&pushing=` | Route (GeoJSON + stats + elevation profile) |
| `GET /api/route/gpx?from=&to=&profile=&pushing=` | The same route as GPX |
| `GET /api/trip?from=&to=\|stop=&km=&hills=` | Up to 3 trips of about `km` (A→B, round trip via a stop, or loop) |
| `GET /api/presets?difficulty=&minKm=&maxKm=&near=&radiusKm=` | Preset routes with filters, easiest (or nearest) first |
| `GET /api/presets/{id}` | One preset route: GeoJSON, statistics, elevation profile, average rating |
| `GET /api/presets/{id}/ratings` | Its ratings and comments |
| `PUT \| DELETE /api/presets/{id}/rating` | Rate it (1–5 stars, optional comment) or take the rating back (signed-in user) |
| `POST /api/auth/register`, `/api/auth/login` | Sign up and sign in (JWT) |
| `GET /api/auth/me` | The signed-in user |
| `GET \| POST \| DELETE /api/saved-routes` | The user's saved routes |
| `GET /api/obstacles?bbox=&status=` | Obstacles in the visible map area (default: waiting and confirmed) |
| `GET /api/obstacles/{id}` | One obstacle report with its votes |
| `POST /api/obstacles` | Report an obstacle (signed-in user, at most 5 an hour) |
| `POST /api/obstacles/{id}/confirm` | Vote on someone else's report: still there or gone |
| `GET /api/obstacles/queue` | Reports waiting for a decision (moderator) |
| `PATCH /api/obstacles/{id}` | Approve, reject or close a report (moderator) |

## Roadmap

- [x] 1. **Idea and planning** – document, diagrams, repository
- [x] 2. **Routing core and import**
  - [x] graph, bike profiles, A\*, route statistics, GPX/GeoJSON, difficulty (`core/`)
  - [x] OSM + elevation importer for Sofia, routing from the console
  - [x] better elevation data (FABDEM) and smoothing
  - [x] trips of a chosen length; stairs check; first real test trips
- [x] 3. **REST API, PostgreSQL schema, Docker Compose**
  - [x] E/R model and schema ([docs/database.md](docs/database.md))
  - [x] Spring Boot API: routes, GPX, trips, sign-up and sign-in (JWT)
  - [x] Docker Compose: database, object storage, API, importer
- [ ] 4. **Web client**: map, route, stats, elevation profile
  - [x] A→B on the map: profiles, strict mode, stats, elevation chart, GPX; Bulgarian / English
  - [x] trips of a chosen length with up to 3 alternatives
  - [x] sign-up, sign-in and saved routes
  - [ ] address search
- [ ] 5. Preset routes, difficulty, filters, ratings
  - [x] catalogue API ("near me" with PostGIS), ratings, catalogue and detail pages
  - [ ] the real routes and calibrated difficulty
- [ ] 6. Obstacles, confirmations, moderator panel
  - [x] reports, votes, moderation; routes and trips go around confirmed obstacles
  - [x] obstacle layer, report form and moderator queue in the web client
  - [ ] photos with reports
- [ ] 7. CI/CD and a local Kubernetes cluster (k3d), then monitoring ← *now*
- [ ] 8. Mobile app, then GPS navigation

## Subjects covered

| Subject | What the project covers |
|---|---|
| **РС** (software development) | Requirements, architecture, REST API, web and mobile clients, tests, Git workflow, documentation |
| **ООП** (OOP) | Graph and router in Java: interfaces (`RoutingProfile`, `PathFinder`), polymorphism, encapsulation, enums, Strategy and Builder patterns, SOLID |
| **БД** (databases) | Normalized schema, 1:N and M:N relations, PostGIS and spatial indexes, Flyway migrations |
| **ВОТ** (virtualization and cloud) | Docker, Docker Compose, Kubernetes, object storage, CI/CD |

## Data attribution

- Road network: © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, ODbL licence.
- Elevation: [FABDEM V1-2](https://data.bris.ac.uk/data/dataset/s5hqmjcdj8yo2ibzi9b4ew3sn), © University of Bristol – Hawker, L. et al. (2022), *A 30 m global map of elevation with forests and buildings removed*, Environmental Research Letters 17 024016 – licensed [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). VeloRoute is a non-commercial school project.
- FABDEM is derived from Copernicus DEM GLO-30, © DLR e.V. 2010–2014 and © Airbus Defence and Space GmbH 2014–2018, provided under the Copernicus programme.
