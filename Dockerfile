# syntax=docker/dockerfile:1

# ---------- Stage 1: build the jar with Maven ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Copy only the build files first so dependency downloads are cached
# and only re-run when pom.xml changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

# Now copy the source and build. Tests run in GitHub Actions (with
# Testcontainers), not here, because there is no Docker/Postgres inside the build.
COPY src src
RUN ./mvnw -B -q package -DskipTests \
 && cp target/*.jar app.jar

# ---------- Stage 2: small runtime image ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Run as a non-root user.
RUN useradd --system --uid 1001 ledgerly
USER ledgerly

COPY --from=build /app/app.jar app.jar

# Render sets PORT (default 10000); locally we fall back to 8080.
ENV PORT=8080
EXPOSE 8080

# Tuned for Render's free plan (512 MB RAM): cap the heap as a share of the
# container's memory and use the lighter Serial GC.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
