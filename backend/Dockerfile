# VeloRoute API. Build from the repository root:
#   docker build -f backend/Dockerfile -t veloroute-api .
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY core/pom.xml core/
COPY importer/pom.xml importer/
COPY backend/pom.xml backend/
# Dependencies first, so they stay cached while only the code changes.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B -pl backend -am dependency:go-offline
COPY core/src core/src
COPY backend/src backend/src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B -pl backend -am package -DskipTests

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 veloroute && mkdir /data && chown veloroute /data
WORKDIR /app
COPY --from=build /src/backend/target/veloroute-backend.jar app.jar
USER veloroute
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=prod \
    VELOROUTE_GRAPH_PATH=/data/graph.bin \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
