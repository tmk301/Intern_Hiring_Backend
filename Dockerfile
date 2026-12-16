# syntax=docker/dockerfile:1

# ==============================================================================
# Stage 1: Build Spring Boot executable JAR (Java 25 + Gradle Wrapper)
# ==============================================================================
FROM eclipse-temurin:25-jdk AS builder

WORKDIR /app

# Copy Gradle wrapper and build definitions first for maximum layer caching
COPY gradlew gradlew
COPY gradle/ gradle/
COPY build.gradle settings.gradle ./

# Normalize LF line endings (safe when building from Windows hosts)
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew

# Pre-warm Gradle dependency cache
RUN ./gradlew dependencies --no-daemon || true

# Copy application source and package the Spring Boot fat JAR
COPY src/ src/
RUN ./gradlew bootJar --no-daemon -x test \
    && cp "$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' | head -n 1)" /app/app.jar

# ==============================================================================
# Stage 2: Hardened non-root runtime image
# ==============================================================================
FROM eclipse-temurin:25-jre

WORKDIR /app

# Ensure curl is available for HEALTHCHECK + create non-root user & writable upload dir
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system appgroup \
    && useradd --system --gid appgroup --no-create-home appuser \
    && mkdir -p /app/uploads/social-media \
    && chown -R appuser:appgroup /app

COPY --from=builder --chown=appuser:appgroup /app/app.jar app.jar

USER appuser

# Container-aware JVM defaults (override via JAVA_OPTS without rebuilding)
# Note: Do NOT hardcode SERVER_PORT so cloud platforms (Render/Cloud Run) can inject PORT.
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD curl -fsS "http://localhost:${PORT:-${SERVER_PORT:-8080}}/api/health" || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
