# CLAUDE.md

Guidance for Claude Code when working in this repository.

## What this is

**VeloRoute** – a bicycle router for Sofia that never routes over stairs (`highway=steps`), bike-forbidden ways or user-reported obstacles, plus a catalogue of preset leisure routes rated by difficulty. School PBL project (TUES, 11th grade) graded across four subjects: РС (software dev), ООП (OOP), БД (databases), ВОТ (virtualization/cloud). The design source of truth is the project idea document (`docs/`, Bulgarian) and the README.

**Current stage: 7 – CI/CD and Kubernetes.** Stages 2–6 are built and their provisional choices were approved by Dimitar on 2026-12-22; what is still open in them is marked in the Work plan below. `core/`, `importer/`, `backend/` and `web/` exist and are tested; the mobile client does not exist yet. When adding code, follow the structure below rather than inventing a new one. Next deadline: the business logic and database phase, due Monday 2026-12-28.

## Working agreement (read first)

The owner (Dimitar) wants to approve every important change. Work in small steps and stop at checkpoints.

**Always ask first (use the AskUserQuestion tool, with a recommended option) before:**
- adding, removing or upgrading a dependency, framework, tool or Maven/npm repository;
- changing the architecture, module layout, tech stack or anything that differs from the idea document or this file;
- changing a database schema (new Flyway migration), a REST endpoint's contract, or the `graph.bin` format;
- changing routing rules, cost coefficients or difficulty weights;
- anything that costs money, creates accounts, touches secrets, DNS, servers or deployments;
- `git commit`, `push`, merge, rebase, opening or merging PRs, deleting branches or files;
- starting a new stage or a `[ASK]` step of the work plan.

**No need to ask for:** writing code and tests inside an approved step, fixing bugs and failing tests you caused, local refactors, reading files, running builds and tests.

**Tasks Claude cannot do itself** (marked `[YOU]` in the plan): accounts and sign-ups, payments, anything in a web UI (GitHub settings, DNS, cloud console), entering secrets, using a phone, riding routes, real-world knowledge of Sofia, and presenting. When you reach one, stop and give Dimitar exact step-by-step instructions (what to click, what to type, what to send back), then wait for him to confirm it is done.

**Keep this file current:** tick `[x]` steps as they finish, update "Current stage", and add new commands to the Commands section. Ticking boxes is not an important change; reordering or adding stages is.

**Git workflow:** one branch per stage (`feature/<stage-name>`), small commits with clear messages, a pull request into `main` at the end of each stage. Dimitar merges PRs.

## Language

- README, code, identifiers, code comments, commit messages: **English**.
- The idea document in `docs/` is in Bulgarian.

## Repository layout

Root `pom.xml` is the Maven parent of all Java modules (Java 25 target, JUnit 6). Package root: `bg.veloroute`.

```
core/       Plain Java library, no frameworks: graph, graph.bin format, profiles, A*, Route, difficulty
backend/    Spring Boot 4 – REST API; depends on core (Spring Boot 3.5 is out of OSS support since June 2026)
importer/   Java batch job: OSM .osm.pbf (osmpbf) + FABDEM elevation (own GeoTIFF reader) → graph.bin; depends on core
web/        React + TypeScript (Vite), MapLibre GL JS, Chart.js; texts in src/i18n.ts (BG + EN)
mobile/     React Native (Expo) + MapLibre React Native
infra/      docker-compose.yml, k8s manifests, GitHub Actions workflows
docs/       idea document, diagrams, API description
```

`core` must stay free of Spring and other framework dependencies so both the importer and the backend can use it.

Web and mobile should share the TypeScript API client/types where practical.

## Architecture rules

- **The road graph is not in the database.** The importer builds it from OSM + FABDEM (bare-earth version of Copernicus DEM GLO-30), writes `graph.bin` to object storage (RustFS locally, S3 in the cloud), and the API loads it into memory at startup. Don't propose storing or querying the graph via PostGIS.
- PostgreSQL 16 + PostGIS holds only: `users`, `saved_routes`, `preset_routes`, `preset_route_waypoints`, `route_ratings`, `obstacles`, `obstacle_confirmations`. The approved E/R model and schema are `docs/database.md` (Bulgarian, also exported as `docs/database.pdf`) and `docs/schema.sql`; enums are `VARCHAR` + `CHECK` with the Java enum names. Geometry is `LINESTRING` / `POINT` in WGS 84 (SRID 4326) with GiST indexes. Schema changes go through **Flyway migrations only**; never edit an applied migration.
- The `api` service must stay **stateless** (it runs as multiple replicas). Auth is JWT.
- Layering in `backend`: controllers → services (`RouteService`, `ObstacleService`) → router / repositories.
- Scope starts with **Sofia only** (bbox extract), not all of Bulgaria. Keep the graph compact (primitive arrays rather than an object per edge) once performance matters.

## Routing core (OOP model) – `core/src/main/java/bg/veloroute/core/`

This is the main OOP and algorithm deliverable; keep it clean and well tested.

- `graph/` – `Node`, `Edge` (record + builder; `reversed()` for two-way), `Graph` (immutable, built with `Graph.builder()`; exposes `neighbours(node)` and `nearestNode(lat, lon)` via a spatial grid), `GraphFile` (`graph.bin` read/write). Enums `WayType`, `Surface`, `BikeAccess`, `Barrier` are stored by ordinal in `graph.bin`: append new values only, bump `GraphFile.VERSION` on any reorder.
- `profile/` – `RoutingProfile` interface (`isTraversable`, `edgeCost`, `minCostPerMetre`, `avoiding(obstacles)`) → abstract `BikeProfile` (Template Method; shared hard rules in a `final isTraversable`) → `CityProfile`, `MountainProfile`, `CargoProfile`. New bike types are new subclasses; the algorithm must not change (Strategy, Open/Closed). `ObstacleAwareProfile` is a Decorator.
- `routing/` – `PathFinder` → `BestFirstPathFinder` (shared search) → `AStarPathFinder`, `DijkstraPathFinder` (test reference). `Route` holds edges, stats (`RouteStats`), elevation profile, `toGeoJson()`, `toGpx()`. `Router` snaps points and routes; `RideableAreas` (connected areas per profile); `TripPlanner` plans trips of a chosen length (A→B, round trip via a stop, loop) as `Trip`s, with `Hilliness`.
- **Trips never use the same street segment or junction twice** (the only exception: a dead-end stretch at home or the stop, ridden out and back). Keep `TripPlannerTest.noTripEverRepeatsAStreetOrJunction` passing.
- `difficulty/` – `DifficultyCalculator`, `DifficultyWeights` (all weights in one record), `Difficulty`.
- `obstacle/` – `Obstacle.blocks(edge)` (within 15 m, ACTIVE only), `ObstacleType`, `ObstacleStatus`.
- The OSM → graph builder (`GraphBuilder.fromOsm(pbf, dem)`) belongs in `importer/`, not `core/`.
- Use enums, never strings, for these domains.

### Hard rules

- `highway=steps`, `bicycle=no`, `access=private`, `highway=motorway|trunk` and ACTIVE obstacles are **never** traversable, in every profile.
- Edge cost = `length × k_surface × k_infra × k_grade` + a fixed barrier penalty in metres (kerb 30, cycle barrier 20). Starting values: infra cycleway 0.7, park/bike-allowed path 0.85, quiet street 1.0, big boulevard without bike lane 1.6, pushing 3.0; surface (city) asphalt 1.0, sett 1.3, gravel 1.4, dirt 1.8; grade `1 + 0.15 × grade%` uphill, 1.0 downhill.
- A* heuristic = haversine distance × `profile.minCostPerMetre()` (currently 0.7 × cheapest surface factor). If a profile can produce a lower product of multipliers, its `minCostPerMetre()` must go down too, or A* stops returning optimal routes. `BikeProfileTest` checks the bound over every tag combination and `PathFinderTest` compares A* with Dijkstra on random graphs – keep both passing. Edge `lengthM` must be ≥ the straight-line distance between its ends.
- Pushing = `highway=footway` with no bicycle tag, outside a park: cost ×3.0, forbidden in strict mode (`new CityProfile(false)`). At most `BikeProfile.MAX_PUSH_M` (50 m) of pushing in one go; riding any edge starts the count again. Exempt: the first stretch when the start has no rideable way, and the last stretch when the destination has none (then the route only pushes on to it). Enforced exactly in `BestFirstPathFinder` (search state = node + push state); profiles expose it through `RoutingProfile.isPushing` / `maxPushM`.
- Bridges/tunnels (`bridge=yes`, `tunnel=yes`): compute grade from the two end elevations only, never from DEM samples along the way. Smooth DEM elevations to remove noise. Use a bare-earth DEM (FABDEM): Copernicus GLO-30 is a surface model and puts roofs and tree tops on the road.
- Route climb/descent ignore bumps under `Route.CLIMB_THRESHOLD_M` (3 m); edge grades are measured over `GraphBuilder.GRADE_WINDOW_M` (100 m).

### Difficulty score

```
S = D_km + 1.5 × (ascent_m / 100) + 0.6 × maxGrade% + 8 × P_unpaved − 4 × P_bikeInfra
S < 20 EASY · 20 ≤ S < 45 MEDIUM · S ≥ 45 HARD
```

The PDF's worked examples (16.3, 34.7, 52.8) are unit tests in `DifficultyCalculatorTest`; the PDF rounds the first one (exact value 16.25).

Coefficients are initial values to be calibrated; keep them in configuration or constants in one place, not scattered.

## Testing

- JUnit 6 (Jupiter) + Mockito for the router and services; Testcontainers (real PostGIS) for repositories. No H2 stand-ins for spatial queries.
- Router tests should use small hand-built graphs (e.g. a short path with steps vs. a longer detour) rather than a real OSM extract.
- Exception: real Sofia trips where walking routes use stairs go into `importer` `SofiaTripsTest` (routed on `data/graph.bin`, skipped if it is missing); add each trip Dimitar reports there.

## Infrastructure order

Docker Compose is the local development environment; the graded deployment is a **local Kubernetes cluster (k3d)** with automatic deploy from CI (ВОТ requirements, decided 2026-12-22). A cloud VM, domain, HPA autoscaling and Terraform are optional. Containers: `frontend` (nginx + React build), `api`, `importer` (weekly CronJob), `db` (PostGIS with a volume), `storage` (RustFS), `prometheus`, `grafana`. Use Compose profiles so db / storage / monitoring can run separately. CI: GitHub Actions runs tests → builds images → pushes to GHCR → deploys.

## Priorities when scope is tight

Must-have: A→B without stairs, bike profiles, route stats + elevation profile, preset routes with difficulty. Important: accounts, saved routes, ratings, obstacle reports, GPX, moderator panel. Must-have for ВОТ: Docker, Kubernetes, CI/CD (see stage 7). Nice-to-have, and the first to drop: mobile GPS navigation, cloud hosting.

## Work plan

Markers: `[Claude]` Claude does it · `[YOU]` Dimitar must do it (Claude gives instructions) · `[ASK]` a decision Dimitar makes before work continues · **Done when** = the stage's exit check. Each stage ends with a checkpoint: Claude summarises what was built, Dimitar reviews and merges the PR, then the next stage starts.

### Stage 1 – Idea and planning ✅
- [x] [YOU] Project idea document (PDF) and whiteboard
- [x] [Claude] README, CLAUDE.md, repository structure
- [ ] [YOU] Copy the idea PDF into `docs/` and update it to Java 25 / Spring Boot 4

### Stage 2 – Routing core and importer (branch `feature/routing-core`)
- [x] [Claude] `core/`: graph, profiles, A*, Route, difficulty, `graph.bin`, 66 tests
- [x] [YOU] Review and merge the `feature/routing-core` PR → merged into `main` by Claude with Dimitar's permission (no PR: the GitHub CLI `gh` is not installed)
- [x] [ASK] Libraries for the importer → **osmpbf** (Maven Central) for OSM; **own small GeoTIFF reader** for the DEM (tiled Float32, DEFLATE, predictor 2 for FABDEM / 3 for Copernicus), no GeoTools
- [x] [ASK] How to cut Sofia → **bounding box inside the importer**: lat 42.55–42.80, lon 23.18–23.48 (Sofia + Vitosha foothills); no osmium
- [x] [Claude] `importer/` module skeleton with a command-line entry point (`ImporterApp`, runnable `importer/target/veloroute-importer.jar`)
- [x] [Claude] Download `bulgaria-latest.osm.pbf` (Geofabrik) and the Copernicus GLO-30 tile `N42 E023` (AWS open data, no account) into the git-ignored `data/` folder
- [x] [Claude] OSM tag → `WayType` / `Surface` / `BikeAccess` / `Barrier` mapping, with a unit test per rule of the tag table (`TagMapper`)
- [x] [Claude] Split ways into edges at junctions; one-way handling (`oneway`, `oneway:bicycle=no`, `cycleway=opposite*`); `leisure=park` areas → `inPark` (closed ways and multipolygon relations); barriers on the edges entering them; fragments under 50 nodes dropped (`GraphBuilder`)
- [x] [Claude] Elevation: sample the DEM per node, smooth, bridge/tunnel rule, grade per edge (5-point spatial average per node, grade window, bridges/tunnels levelled between their ends)
- [x] [ASK] Elevation noise: Copernicus is a surface model (buildings, trees), so climbs are overstated (centre → Южен парк: +35 m net, but +91 m total climb, max grade 16.6 %) → **both**: bare-earth FABDEM (CC BY-NC-SA, non-commercial) and stronger smoothing
- [x] [Claude] Switch to FABDEM (tile `N42E023_FABDEM_V1-2.tif`, reader gained predictor 2); grade window 60 → 100 m; climb ignores bumps under 3 m. Test trips, Copernicus → FABDEM: centre → Южен парк +91 m / 16.6 % → +35 m / 8.8 %; Люлин → Младост +199 m / 23.9 % → +99 m / 11.0 %; НДК → Бояна +203 m → +160 m
- [x] [ASK] The 50 m pushing limit → **exact, in the search, per stretch**; route ends on footways exempt. No `graph.bin` change. Before: test trips pushed up to 116 m / 233 m in one go mid-route; after: ≤ 31 m, A* = Dijkstra cost, routes ≤ 0.6 s. 300 random starts → centre: 0 / 1 without route (an enclosed pocket in Младост whose exits are > 50 m footways)
- [x] [Claude] Write `graph.bin`; report node/edge count, file size, memory and import time — Sofia: 33 s, 310k nodes, 662k edges, 517 parks, `graph.bin` 32 MB (reload 1.8 s), 110 MB heap, import peak 1.2 GB RSS; test routes 80–630 ms
- [x] [ASK] Packaging the importer as a runnable jar → **maven-shade plugin**
- [x] [Claude] Snap start/end to the nearest node the profile can actually leave (`core` `Router`; fixed the strict-mode "no route" on the Люлин → Младост trip); snap only into the profile's main network (`RideableAreas`, cached per profile; fixed "no route" from метростанция Г. М. Димитров to УНСС, whose campus point snapped to a 2-node island)
- [x] [Claude] Console command: `route --from lat,lon --to lat,lon [--profile city|mountain|cargo] [--strict]` → stats + `route.geojson` (+ `--gpx`)
- [x] [Claude] Automated stairs check `check-stairs` (`StairsCheck`): routes around every flight of stairs, city with and without pushing. Sofia: 3,219 flights, **0 routes use stairs**, city detour median 123 m; 59 flagged (detours > 1 km, stairs as the only link to ≥ 500 m of way, one-way dead ends) – all traced to OSM data (underpasses, escalators, single steps on paths), no importer bugs. Run it after every import
- [ ] [YOU] Name 5–10 real trips in Sofia you know well, including at least 3 where Google's walking route uses stairs (so far: Младост 1 metro → ТУЕС, in `SofiaTripsTest`)
- [ ] [YOU] Open each `route.geojson` on geojson.io and judge it; report wrong turns, missing paths and stairs
- [ ] [Claude] Fix import and tag-mapping problems found; add each case as a regression test
- [ ] [ASK] If memory or speed is a problem: switch `Graph` to primitive arrays
- [x] [ASK] Trips of a chosen length → **all three modes**: A→B with a target distance, A→stop→A round trip (home → shop → home), A→A loop; **never the same street segment or junction twice** (home/stop excepted as ends); hilliness **flat / some hills / hilly** (the easy/medium/hard rating is shown, not chosen); length within ±10 %, up to 3 alternatives
- [x] [Claude] `TripPlanner` in `core`: via points on an ellipse (A→B, round trip) or a triangle (loop), legs routed with every earlier node forbidden (`NodeExcludingProfile`), candidates scored on length, hilliness and bike-friendliness, distinct alternatives; tests on hand-built grids, incl. a property test that no trip ever repeats a node. A home/stop at the end of a dead-end street rides that stretch out and back (unavoidable); one-way streets are not dead ends
- [x] [Claude] Console command `trip`; Sofia: metro Г. М. Димитров → УНСС 10 km → 9.64 km; home → metro → home 6 km → 6.09 km; loops 10–15 km within ±6 %; "hilly" from Южен парк picks 14 m/km, "flat" 3 m/km. 108 random trips checked independently: none repeats a street or junction or uses stairs. Planning takes 1.3–2.8 s (worst 5.6 s: legs that turn out impossible search the whole city – cap the search if it matters)
- **Done when:** routes for your test trips avoid stairs, look sensible, and take well under 1 s each

### Stage 3 – Backend and database (branch `feature/backend`)
- [ ] [ASK] Exact Spring Boot 4.x version; API docs with springdoc-openapi or not → **approved 2026-12-22:** Spring Boot 4.2.0 (4.0 loses OSS support on 31 Dec 2026), springdoc-openapi 3.2.1 (`/swagger-ui.html`); JWT via Spring Security's resource server (Nimbus, HS256), no extra JWT library
- [x] [Claude] `backend/` module: Spring Boot app, Actuator (liveness/readiness probes), config profiles (`local` reads `infra/.env`, `prod` takes everything from the environment)
- [x] [Claude] `infra/docker-compose.yml` with `db` (PostGIS 16) and `minio`, plus `infra/.env.example`
- [ ] [ASK] MinIO no longer publishes free Docker images (Docker Hub and Quay copies gone since late 2025) → **approved 2026-12-22:** Chainguard's free `chainguard/minio:latest` (only `latest` is free, no health check possible); storage scripts use the AWS CLI so any S3-compatible server works. Alternatives: SeaweedFS, Garage, RustFS
- [ ] [YOU] Copy `infra/.env.example` to `infra/.env` and choose the local passwords
- [x] [ASK] E/R model and schema → `docs/database.md` + `docs/schema.sql` (refined from the idea PDF: waypoints table, difficulty inputs, saved trips, integrity rules; checked on PostGIS 16)
- [x] [Claude] Flyway `V1__init.sql` from `docs/schema.sql` (same SQL, only comments differ)
- [x] [Claude] Load `graph.bin` at startup (file locally; in Docker a `graph-fetch` step copies it from MinIO into a volume first – an init container in Kubernetes); readiness check waits for the graph and the per-profile networks (≈ 10 s)
- [x] [Claude] `RouteService`, `GET /api/route`, `GET /api/route/gpx`; "no route" response suggests allowing pushing; points outside the map → 422
- [x] [Claude] `GET /api/trip` (A→B with target km, round trip via a stop, loop; hilliness) returning up to 3 alternatives
- [x] [Claude] Auth: register and login with JWT, BCrypt passwords, roles USER / MODERATOR; `GET /api/auth/me`
- [x] [Claude] Saved routes API (`GET | POST | DELETE /api/saved-routes`, own routes only; trips keep mode, km, hilliness and stop), mapped with Hibernate Spatial (JTS)
- [x] [Claude] Testcontainers tests for repositories, MockMvc tests for controllers (39 backend tests; Docker-based ones skip without Docker)
- [x] [Claude] Dockerfiles for `api` and `importer`; add both to Compose (importer + `graph-upload` under the `import` profile). Checked: `docker compose up` → real Sofia routes in 0.17–0.6 s, trips 1–1.8 s
- **Done when:** `docker compose up` starts db, MinIO and API, and `curl` returns a route as GeoJSON

- [x] [YOU] Review the `feature/backend` branch and the provisional choices above; Claude merges it into `main` once approved (merged with stages 4–7 in one PR from `feature/cloud`)

### Stage 4 – Web client (branch `feature/web`)
- [ ] [ASK] UI language (Bulgarian, English, or both) and address search provider (Nominatim with its 1 request/s limit vs. Photon) → **approved 2026-12-22:** both languages (all texts in `web/src/i18n.ts`, Bulgarian default, switch in the header); no address search yet (Photon recommended: made for search-as-you-type, Nominatim's policy forbids it)
- [ ] [ASK] Shown riding time assumes 15 km/h (`web/src/format.ts`); the idea document lists "expected time" but no speed
- [x] [Claude] `web/`: Vite 8 + React 19 + TypeScript 7, typed API client, Vitest unit tests (7)
- [x] [Claude] MapLibre map with OpenFreeMap tiles and OSM / FABDEM / Copernicus attribution
- [ ] [Claude] Pick A and B by click or address search; profile selector; strict-mode toggle → click, drag and swap done; address search waits for the provider decision
- [x] [Claude] Draw the route; stats panel; elevation chart (Chart.js); GPX download
- [x] [Claude] Trip mode: target km, optional stop, hilliness; show the alternatives side by side (list on the left, the chosen one highlighted on the map, the others faint; GPX of the chosen trip). Checked: 12 km loop → 12.50 / 12.61 / 12.34 km; 6 km home → stop → home → 6.00 / 6.09 / 5.84 km
- [x] [Claude] Sign up / login screens, saved routes ("Запазени" tab: list, show on the map, GPX, delete, open an A→B route again in the planner; save under every route and ride; an expired or refused token signs out with a note). The JWT is kept in `localStorage` until it expires → **approved 2026-12-22** (simple and fine for bearer tokens with no CSRF risk, but readable by any script injected into the page; the alternative is an httpOnly cookie, which changes the auth endpoints). Fixed on the way: the Vite and nginx proxies now pass the browser's `Host` on, otherwise Spring took every POST for a cross-origin request (403) and wrote internal addresses into `Location` headers
- [x] [Claude] `frontend` Dockerfile (nginx) and Compose service (`/api` proxied to the API, so one origin; port `WEB_PORT`, default 3000). Checked in Brave against the Docker stack
- [ ] [YOU] Use it on a computer and on your phone's browser; send UX feedback
- **Done when:** the whole A→B flow works in the browser against the Docker Compose backend

### Stage 5 – Preset routes (branch `feature/presets`)
- [x] [Claude] 7 sample presets in `presets.json`, each described as a sample (5 easy, 1 medium, 1 hard), to be replaced by real ones
- [ ] [YOU] Choose 8–15 real routes (e.g. Южен парк – Борисова градина, Витоша – Бояна) and send their waypoints or GPX files from rides you did
- [x] [Claude] Import presets: route through the waypoints, compute stats and difficulty, store in `preset_routes` → **approved 2026-12-22:** presets are waypoints in `backend/src/main/resources/presets.json` (`"lat,lon"` strings, name, area, description, profile; empty until Dimitar's routes arrive); the API re-routes and upserts them by name every time it loads a graph (`PresetSync`, `Router.routeVia`, PostgreSQL advisory lock so one replica writes); routed with pushing allowed (≤ 50 m, also checked across waypoints); presets removed from the file are logged, not deleted (their ratings are users' data). Checked with 4 sample routes on the real graph (scratchpad only, not committed): stored in 1.5 s
- [x] [Claude] `GET /api/presets` with difficulty / length / "near me" (PostGIS `ST_DWithin` on `start_location::geography`) filters; detail endpoint (`GET /api/presets/{id}`: the same GeoJSON as `/api/route` plus `properties.preset`, routed again in memory for the elevation profile, cached per graph; 0.2 s first, 0.05 s after)
- [x] [Claude] Ratings and comments API; catalogue and detail pages in the web client ("Каталог" tab: filters, start points on the map, detail with stats, elevation, GPX, ratings) → **approved 2026-12-22:** `PUT | DELETE /api/presets/{id}/rating` (one rating per user, rating again replaces it, as the table's key allows) and `GET /api/presets/{id}/ratings`, instead of the README's planned `POST /api/presets/{id}/ratings`
- [ ] [YOU] Rate how hard each preset felt to you (easy / medium / hard)
- [ ] [ASK] Calibrated difficulty weights proposed by Claude from your ratings
- **Done when:** the catalogue shows all presets with difficulty that matches your judgement

### Stage 6 – Obstacles and moderation (branch `feature/obstacles`)
- [ ] [ASK] How many confirmations activate or resolve an obstacle; whether a moderator's approval is enough on its own → **approved 2026-12-22:** 2 "still there" votes make a report ACTIVE; 2 "gone" votes that outnumber "still there" make it RESOLVED; a moderator's decision is enough on its own and always wins (role checked in the database, not only in the token); the reporter cannot vote on their own report; all numbers in `ObstacleProperties` (`veloroute.obstacles.*`)
- [ ] [Claude] Report endpoint with optional photo upload to MinIO (size and type checks, strip GPS metadata from photos) → reports without photos done (`POST /api/obstacles`); **photo upload postponed** (Dimitar, 2026-12-22): it needs an S3 client dependency (AWS SDK v2 or the MinIO Java client)
- [x] [Claude] Confirm endpoint, status changes, rate limiting against spam (`POST /api/obstacles/{id}/confirm`, one vote per user that can be changed; `PATCH /api/obstacles/{id}` for moderators, `GET /api/obstacles/queue`; at most 5 reports per user per hour → 429)
- [x] [Claude] Router loads ACTIVE obstacles near the requested route and avoids them (`ActiveObstacles`: box around the points + 2 km, + half the target length for trips; `RoutingProfile.avoiding`). Checked on the real graph: НДК → Орлов мост 2139 m → 2638 m once an obstacle on the way became ACTIVE
- [x] [Claude] Map layer with obstacles; report form; moderator panel (red = ACTIVE, amber = PENDING; card with votes; "Модерация" link in the account bar for moderators: show on the map, approve, reject). Checked in the browser on desktop and phone width
- [ ] [YOU] Create your moderator account (Claude gives the one SQL command) and test the full report → confirm → avoid flow
- **Done when:** a reported and approved obstacle changes the computed route

### Stage 7 – CI/CD and cloud (branch `feature/cloud`)
- [x] [Claude] GitHub Actions: build and test on every push and PR (`.github/workflows/ci.yml`: `./mvnw -B verify` with Testcontainers in the runner's Docker, web `npm ci`/test/build; first run on `feature/cloud` green, Java 69 s, web 16 s; the repo is public, so Actions minutes are free)
- [ ] [YOU] Ask your teacher or org admin to protect `main` (PRs required, CI must pass), if the org allows it
- [x] [Claude] Build images and push them to GitHub Container Registry (the `images` job in `ci.yml`: `ghcr.io/tues-pbl-2026-2027/veloroute-api|frontend|importer`, tags = short commit and `latest`, on pushes to `main`). The first push of each new package was refused once (`denied`); rerunning the job fixed it. The packages are private

ВОТ requirements (course document): every component in its own container with its own multi-stage Dockerfile and `.dockerignore`, official or verified images for the database and helper services, non-root (bonus); Compose with custom networks and a database volume; a local Kubernetes cluster with YAML manifests in the repository (Deployment / StatefulSet per component, ClusterIP inside, NodePort / LoadBalancer / Ingress outside, ConfigMap and Secret with nothing hardcoded, PV + PVC for the database); a pipeline that runs on push to `main`: build and test → images with unique tags to a registry → deploy to the cluster (rolling update). Defence: change something visible, push, watch the pipeline and pods, `kubectl logs`, delete the database pod and show the data is still there.

- [x] [Claude] Compose: custom networks (`public`, `internal`); `frontend` as non-root (nginx listens on 8080 in the container)
- [x] [ASK] Official or verified images → `chainguard/minio` had no Docker Hub badge, replaced by **RustFS** `rustfs/rustfs:1.0.7` (2026-12-22; service `storage`, `.env` keys `STORAGE_USER` / `STORAGE_PASSWORD`). `postgis/postgis` is Docker-Sponsored Open Source, `postgres` official, `amazon/aws-cli` a verified publisher
- [x] [Claude] `kubectl` 1.35.5 and `k3d` 5.9.0 in `~/.local/bin`; manifests in `infra/k8s/` + `infra/kustomization.yaml` (PostGIS StatefulSet with PV + PVC, RustFS + PVC, API ×2 with a `graph-fetch` init container, frontend ×2, suspended importer CronJob, Ingress; ConfigMap, Secret created from the untracked `infra/.env`), `infra/k8s-up.sh`, `infra/k8s-deploy.sh`. Checked with locally built images: app on http://localhost:8081, a user survives deleting the `db-0` pod, rolling update with 287 of 287 requests answered, app and data back after `k3d cluster stop` / `start`. The importer job ran in the cluster (`create job --from=cronjob/importer`), and the stored graph survives deleting the storage pod
- [ ] [YOU] Copy `infra/.env.example` to `infra/.env` (Claude gives the steps)
- [ ] [Claude] Deploy job on a self-hosted runner: commit-SHA image tags, `kubectl rollout status` → written (`deploy` in `ci.yml`, skipped until the repository variable `DEPLOY_ENABLED` is `true`); untested, including pulling the private images from ghcr.io
- [ ] [YOU] Register the runner on this computer and require approval for outside contributors' workflows (the repo is public, so a fork's PR could otherwise run code on the laptop)
- [ ] [YOU] Rehearse the defence demo
- [ ] [ASK] Optional: weekly graph rebuild, Prometheus + Grafana, cloud VM with a domain and HTTPS
- **Done when:** a push to `main` is tested and deployed to the local cluster automatically, and data survives deleting the database pod

### Stage 8 – Mobile app (branch `feature/mobile`)
- [ ] [ASK] How to share TypeScript code with `web/` (npm workspaces or a shared folder)
- [ ] [Claude] `mobile/`: Expo app. MapLibre needs native code, so it uses an Expo development build, not Expo Go
- [ ] [YOU] Install the development build on your Android phone (Claude gives the steps; iOS needs a Mac or a paid Apple account)
- [ ] [Claude] Map, A→B route, profiles, stats, preset catalogue
- [ ] [YOU] Test outside on real streets
- [ ] [ASK] Optional: GPS navigation with turn instructions and rerouting
- **Done when:** the app shows and follows a route on your phone

### Stage 9 – Final polish and presentation
- [ ] [Claude] Update README, API description and diagrams to match what was built
- [ ] [Claude] Make sure each subject (РС, ООП, БД, ВОТ) has clear evidence in the repository; list it for the presentation
- [ ] [YOU] Prepare and rehearse the presentation and live demo
- [ ] [YOU] Final check of the PDF in `docs/`, then present

## Commands

Use the Maven wrapper from the repo root (no global Maven needed; JDK 25+ required):

```bash
./mvnw test                                  # build and test all Java modules
./mvnw -pl core test                         # only core
./mvnw -pl core test -Dtest=PathFinderTest   # one test class
./mvnw -pl core,importer test                # importer (needs core built in the same run)
./mvnw package                               # also builds importer/target/veloroute-importer.jar
./mvnw -pl core,backend test                 # backend (Testcontainers tests need Docker, else skipped)
```

Backend and Docker (from the repo root; secrets in `infra/.env`, copied from `infra/.env.example`):

```bash
docker compose -f infra/docker-compose.yml up -d --build      # db, storage, graph-fetch, API on :8080 (API_PORT)
docker compose -f infra/docker-compose.yml up -d db           # only the database, for the API from the repo:
java -jar backend/target/veloroute-backend.jar                # profile "local": infra/.env + data/graph.bin
docker compose -f infra/docker-compose.yml --profile import run --rm graph-upload   # import in Docker → object storage
docker compose -f infra/docker-compose.yml up -d --force-recreate graph-fetch api   # reload the new graph
```

Web client (from `web/`, Node.js 22): `npm install`, `npm run dev` (http://localhost:5173, `/api` → `VELOROUTE_API`, default http://localhost:8080), `npm test`, `npm run build`. In Docker it is the `frontend` service on http://localhost:3000.

Kubernetes (k3d; secrets from `infra/.env`; needs `data/graph.bin`):

```bash
infra/k8s-up.sh                  # create the cluster (once), the Secret, build the images, deploy → http://localhost:8081
infra/k8s-deploy.sh local        # rebuild and roll out after a code change
kubectl -n veloroute get pods    # also: logs deploy/api -c api · delete pod db-0
k3d cluster delete veloroute     # removes the cluster and its database
```

CI: `.github/workflows/ci.yml` runs on every push and PR; results under the repo's Actions tab (or `https://api.github.com/repos/TUES-PBL-2026-2027/11B_11_Dimitar_Myashkov/actions/runs`).

API description: `http://localhost:8080/swagger-ui.html`. Health: `/actuator/health/liveness`, `/actuator/health/readiness`.

Preset routes: `backend/src/main/resources/presets.json` (waypoints only), synced into `preset_routes` on every graph load; another file with `VELOROUTE_PRESETS_SOURCE=file:/path/presets.json`. The log line `Preset routes: N stored` and warnings name presets that could not be routed.

Importer jar (run from the repo root, after downloading the data below):

```bash
java -jar importer/target/veloroute-importer.jar build --osm data/bulgaria-latest.osm.pbf \
    --dem data/N42E023_FABDEM_V1-2.tif --out data/graph.bin      # ~25 s, area defaults to Sofia
java -jar importer/target/veloroute-importer.jar route --graph data/graph.bin \
    --from 42.6977,23.3219 --to 42.6680,23.3060 [--profile city|mountain|cargo] [--strict] [--gpx route.gpx]
java -jar importer/target/veloroute-importer.jar trip --graph data/graph.bin --from 42.6977,23.3219 \
    [--to lat,lon | --stop lat,lon] --km 10 [--hills flat|some|hilly] [--out trip]   # writes trip-1..3.geojson
java -jar importer/target/veloroute-importer.jar check-stairs --graph data/graph.bin \
    [--report stairs-report.geojson] [--top 20]      # ~10 s; run after every import
```

Exit codes: 0 OK (route found / no route uses stairs), 1 no route, 2 usage error, 3 I/O failure, 4 a route used stairs (bug).

Map data lives in the git-ignored `data/` folder. `FabdemTileTest` and `CopernicusTileTest` are skipped if their tile is missing. To download:

```bash
mkdir -p data && cd data
curl -LO https://download.geofabrik.de/europe/bulgaria-latest.osm.pbf
# FABDEM comes only as 10°×10° zips (2.1 GB); keep the one Sofia tile (27 MB)
curl -LO https://data.bris.ac.uk/datasets/s5hqmjcdj8yo2ibzi9b4ew3sn/N40E020-N50E030_FABDEM_V1-2.zip
unzip -j N40E020-N50E030_FABDEM_V1-2.zip N42E023_FABDEM_V1-2.tif && rm N40E020-N50E030_FABDEM_V1-2.zip
# optional, for comparison: the Copernicus surface model (41 MB)
curl -LO https://copernicus-dem-30m.s3.amazonaws.com/Copernicus_DSM_COG_10_N42_00_E023_00_DEM/Copernicus_DSM_COG_10_N42_00_E023_00_DEM.tif
```

When a new module is created, add its commands here.

## Data attribution

OSM data is ODbL ("© OpenStreetMap contributors") and must be credited on the map. FABDEM V1-2 (University of Bristol, Hawker et al. 2022) is **CC BY-NC-SA 4.0**: credit it on the map, keep the project non-commercial, and share derived elevation data under the same licence; it is derived from Copernicus DEM, which needs its attribution too. Never commit `.osm.pbf`, DEM GeoTIFFs or `graph.bin`; they belong in object storage and `.gitignore`.
