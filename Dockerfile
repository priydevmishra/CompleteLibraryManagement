# Backend image for Render (or any Docker host).
# Build:  docker build -t library-backend .
# Run:    docker run -p 8080:8080 --env-file .env library-backend
# Every secret (DB_*, REDIS_URL, JWT_SECRET, ...) comes from environment variables: nothing is baked in.

# ---------- 1. Build the jar ----------
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app

# Download dependencies first, so this layer is cached until pom.xml changes
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src/ src/
# Tests need no database and run on every PR locally / in CI; skip them here to keep deploys fast
RUN ./mvnw -B -q package -DskipTests && cp target/librarymanagement-*.jar app.jar

# ---------- 2. Small runtime image ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

# Don't run as root
RUN groupadd --system spring && useradd --system --gid spring spring
COPY --from=build --chown=spring:spring /app/app.jar app.jar
USER spring

# Render's free instance has 512 MB. Keep the heap well below that, use the lightweight GC,
# and run the JVM in Indian time so due dates and the 09:00 / 10:00 reminders match the library's day.
# Override any of this with a JAVA_OPTS environment variable on Render.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k -XX:ReservedCodeCacheSize=64m -XX:+ExitOnOutOfMemoryError -Duser.timezone=Asia/Kolkata"

# The app listens on $PORT (Render sets it), or 8080 when PORT is not set
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
