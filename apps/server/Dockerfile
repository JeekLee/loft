# syntax=docker/dockerfile:1
# Loft server image. Build context is the repository root (the protobuf schemas in
# packages/protocol/proto are compiled into :protocol; identity-infra copies the web's avatar manifest and
# world-infra the Tiled maps maps/*.tmj onto their classpaths, ruling R8):
#   docker build -f apps/server/Dockerfile .
# docs/ is not in the build context (.dockerignore), hence -Ploft.skipContextMapCheck=true: the cross-BC module
# check (loft.module-boundaries) runs in every local build instead.
# Base images are multi-arch; on this host (and OCI) they resolve to arm64.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY packages/protocol/proto packages/protocol/proto
COPY apps/web/public/assets/art/avatar/avatar-manifest.json apps/web/public/assets/art/avatar/avatar-manifest.json
COPY apps/web/public/assets/art/palette.json apps/web/public/assets/art/palette.json
COPY maps/*.tmj maps/
COPY apps/server apps/server
WORKDIR /src/apps/server
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon --console=plain -Ploft.skipContextMapCheck=true :runnable:server:bootJar \
 && cp "$(find runnable/server/build/libs -name '*.jar' ! -name '*-plain.jar' | head -n 1)" /app.jar

FROM eclipse-temurin:21-jre
RUN groupadd --system loft && useradd --system --gid loft --home-dir /app --no-create-home loft
WORKDIR /app
COPY --from=build --chown=loft:loft /app.jar /app/app.jar
USER loft
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
