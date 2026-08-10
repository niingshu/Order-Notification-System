# --- Stage 1: Build the application ---
FROM public.ecr.aws/docker/library/maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

# Cache dependencies by copying pom.xml first
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy source code and build the fat JAR
COPY src ./src
RUN mvn clean package -DskipTests

# --- Stage 2: Create the secure, lightweight runtime ---
FROM public.ecr.aws/docker/library/eclipse-temurin:21-jre-alpine
WORKDIR /app

# Create a non-root system user for security. Kept above the COPY so a code change
# does not invalidate this layer.
RUN addgroup -S spring && adduser -S spring -G spring

# Copy only the compiled JAR from the builder stage. Pinned to the artifactId so a
# stray jar in target/ can't be picked up instead. Left owned by root: the app only
# needs to read it, and this way it cannot overwrite its own artifact.
COPY --from=builder /build/target/order-notification-system-*.jar app.jar

USER spring:spring

EXPOSE 8080
# Exec form, so the JVM is PID 1 and the SIGTERM ECS sends on every deploy reaches it
# directly - that is what makes server.shutdown=graceful actually run.
# MaxRAMPercentage sizes the heap from the ECS task memory limit instead of the
# container-unaware default.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]