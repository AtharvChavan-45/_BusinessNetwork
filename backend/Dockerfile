# syntax=docker/dockerfile:1
# Multi-arch (linux/arm64 on Apple Silicon, linux/amd64 in CI) build for the Spring Boot API.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package && cp target/fbn-backend-*.jar /app.jar

FROM eclipse-temurin:21-jre
# Apply Ubuntu security updates published after the base image was built (e.g. glibc fixes).
RUN apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/*
RUN groupadd --system fbn && useradd --system --gid fbn --home /app fbn && mkdir -p /app/data/uploads && chown -R fbn:fbn /app
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
USER fbn
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError" \
    STORAGE_LOCAL_DIR=/app/data/uploads
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
