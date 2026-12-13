# Stage 1: Build and verify the application
FROM eclipse-temurin:17-jdk-jammy AS builder
WORKDIR /app

# Run the build as a non-root user: the embedded PostgreSQL used by the test
# suite refuses to start when executed as root.
RUN groupadd --system buildgroup && \
    useradd --system --gid buildgroup --create-home builduser && \
    chown -R builduser:buildgroup /app

COPY --chown=builduser:buildgroup gradlew settings.gradle build.gradle ./
COPY --chown=builduser:buildgroup gradle ./gradle
RUN chmod +x gradlew

USER builduser

RUN ./gradlew dependencies --no-daemon

COPY --chown=builduser:buildgroup src ./src

# Run the full verification suite (spotless + tests + JaCoCo coverage) against a
# self-provisioned embedded PostgreSQL, then package the executable jar.
RUN ./gradlew check --no-daemon && \
    ./gradlew bootJar --no-daemon

# Stage 2: Minimal production runtime
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

RUN groupadd --system appgroup && useradd --system --gid appgroup appuser
USER appuser

COPY --from=builder /app/build/libs/app.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
