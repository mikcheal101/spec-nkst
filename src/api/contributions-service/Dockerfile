# syntax=docker/dockerfile:1

# ---------- Build ----------
FROM maven:3.10.2-eclipse-temurin-25-noble AS build
WORKDIR /build

# The service is a standalone Maven module: no shared reactor modules to
# install first (unlike api-service).
COPY contributions-service ./contributions-service
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -f contributions-service/pom.xml clean package -Dmaven.test.skip=true -Djacoco.skip=true

# ---------- Runtime ----------
FROM eclipse-temurin:25.0.5.1_2-jre-noble AS runtime
WORKDIR /app

# Use an explicit numeric UID/GID. The chart sets runAsNonRoot, and the kubelet
# cannot verify a named user such as "app" is non-root.
RUN groupadd --gid 10001 app && \
    useradd --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

COPY --from=build /build/contributions-service/target/*.jar app.jar
RUN chown -R app:app /app
USER 10001:10001

EXPOSE 85

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
