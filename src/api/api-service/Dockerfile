# syntax=docker/dockerfile:1

# ---------- Build ----------
FROM maven:3.10.2-eclipse-temurin-25-noble AS build
WORKDIR /build

# Shared modules must be installed before the service can build
COPY modules/jwt/mikkytrionze-jwt-security-starter ./modules/jwt/mikkytrionze-jwt-security-starter
COPY modules/grpc-proto/mikkytrionze-grpc-proto ./modules/grpc-proto/mikkytrionze-grpc-proto
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -f modules/jwt/mikkytrionze-jwt-security-starter/pom.xml install -Dmaven.test.skip=true -Djacoco.skip=true && \
    mvn -q -f modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml install -Dmaven.test.skip=true -Djacoco.skip=true

COPY api-service ./api-service
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -f api-service/pom.xml clean package -Dmaven.test.skip=true -Djacoco.skip=true

# ---------- Runtime ----------
FROM eclipse-temurin:25.0.5.1_2-jre-noble AS runtime
WORKDIR /app

# Use an explicit numeric UID/GID. The chart sets runAsNonRoot, and the kubelet
# cannot verify a named user such as "app" is non-root.
RUN groupadd --gid 10001 app && \
    useradd --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

COPY --from=build /build/api-service/target/*.jar app.jar
RUN chown -R app:app /app
USER 10001:10001

EXPOSE 82 7075

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
