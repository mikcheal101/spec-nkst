# syntax=docker/dockerfile:1

# ---------- Build ----------
FROM maven:3.10.2-eclipse-temurin-25-noble AS build
WORKDIR /build

# Standalone Maven module: no shared reactor modules to install first
# (unlike api-service and announcement).
COPY audit-ledger-service ./audit-ledger-service
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -f audit-ledger-service/pom.xml clean package -Dmaven.test.skip=true -Djacoco.skip=true

# ---------- Runtime ----------
FROM eclipse-temurin:25.0.5.1_2-jre-noble AS runtime
WORKDIR /app

# Use an explicit numeric UID/GID. The chart sets runAsNonRoot, and the kubelet
# cannot verify a named user such as "app" is non-root.
RUN groupadd --gid 10001 app && \
    useradd --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

COPY --from=build --chown=10001:10001 /build/audit-ledger-service/target/*.jar app.jar

# Container-aware heap sizing, a non-zero exit on OOM, and UTC wall clock
# (server timestamps are UTC data by spec). No secrets, no build args.
ENV JAVA_TOOL_OPTIONS="-XX:InitialRAMPercentage=50.0 -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"

USER 10001:10001

EXPOSE 86

# Actuator health on the runtime port. The JRE image ships bash but no
# curl/wget, so the check speaks HTTP over /dev/tcp and fails on any non-200
# status line (actuator answers 503 when the service is DOWN).
HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=10 \
    CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/86 || exit 1; printf "GET /actuator/health HTTP/1.0\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n" >&3; read -r line <&3; case "$line" in *" 200"*) exit 0;; *) exit 1;; esac'

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
