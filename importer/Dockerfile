# VeloRoute importer: OSM extract + FABDEM tile → graph.bin. Build from the repository root:
#   docker build -f importer/Dockerfile -t veloroute-importer .
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY core/pom.xml core/
COPY importer/pom.xml importer/
COPY backend/pom.xml backend/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B -pl importer -am dependency:go-offline
COPY core/src core/src
COPY importer/src importer/src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B -pl importer -am package -DskipTests

FROM eclipse-temurin:25-jre
# /output is where the graph is written; a fresh volume mounted there takes its owner.
RUN useradd --system --uid 10001 veloroute && mkdir /output && chown veloroute /output
WORKDIR /app
COPY --from=build /src/importer/target/veloroute-importer.jar importer.jar
USER veloroute
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "/app/importer.jar"]
# Default: build the Sofia graph from the files mounted at /input into /output.
CMD ["build", "--osm", "/input/bulgaria-latest.osm.pbf", "--dem", "/input/N42E023_FABDEM_V1-2.tif", \
     "--out", "/output/graph.bin"]
