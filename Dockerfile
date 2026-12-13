# Stage 1: Build and verify the application
FROM eclipse-temurin:17-jdk-jammy AS builder
WORKDIR /app

# Install PostgreSQL 16 (matching production) so the DB-backed test suite can run
# during the build. The official PGDG repo is required since jammy only ships PG 14.
RUN apt-get update && \
    apt-get install -y --no-install-recommends ca-certificates wget gnupg && \
    wget --quiet -O - https://www.postgresql.org/media/keys/ACCC4CF8.asc | gpg --dearmor -o /usr/share/keyrings/postgresql.gpg && \
    echo "deb [signed-by=/usr/share/keyrings/postgresql.gpg] https://apt.postgresql.org/pub/repos/apt jammy-pgdg main" > /etc/apt/sources.list.d/pgdg.list && \
    apt-get update && \
    apt-get install -y --no-install-recommends postgresql-16 postgresql-contrib-16 && \
    rm -rf /var/lib/apt/lists/*

COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon

COPY src ./src

# Start a local PostgreSQL, provision the test database, then run the full
# verification suite (spotless + tests + JaCoCo coverage) before packaging.
RUN service postgresql start && \
    until pg_isready -q -h localhost -p 5432; do sleep 1; done && \
    su postgres -c "psql -v ON_ERROR_STOP=1 -c \"CREATE ROLE admin WITH SUPERUSER LOGIN PASSWORD 'admin';\"" && \
    su postgres -c "createdb -O admin store" && \
    SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/store \
    SPRING_DATASOURCE_USERNAME=admin \
    SPRING_DATASOURCE_PASSWORD=admin \
    ./gradlew check --no-daemon && \
    ./gradlew bootJar --no-daemon

# Stage 2: Minimal production runtime
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

RUN groupadd --system appgroup && useradd --system --gid appgroup appuser
USER appuser

COPY --from=builder /app/build/libs/app.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
