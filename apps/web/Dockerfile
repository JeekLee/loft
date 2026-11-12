# syntax=docker/dockerfile:1
# Loft web image: Vite build served by nginx, which also reverse-proxies the server.
# Build context is the repository root (pnpm workspace):
#   docker build -f apps/web/Dockerfile .

FROM node:24-alpine AS build
ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0 \
    HUSKY=0 \
    PNPM_HOME=/pnpm
RUN corepack enable
WORKDIR /src
# Workspace manifests first so the dependency layer is cached across source edits.
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml .npmrc ./
COPY apps/web/package.json apps/web/
COPY packages/protocol/package.json packages/protocol/
RUN --mount=type=cache,target=/pnpm/store \
    corepack pnpm install --frozen-lockfile --ignore-scripts --filter "@loft/web..."
COPY packages/protocol packages/protocol
COPY apps/web apps/web
# M8 ships one UI shell without a rollout flag.
# Production feature flags (parallel rule 11). Set here, never in apps/web/.env.production: .dockerignore drops every
# .env.* from the build context, so such a file would change local builds but not this image (M4 final review I2).
# Studios shipped in M4, voice in M3 (ruling R24), playback in M5, perform in M6, studio management in M12, bag library in M14, friends in M16, studio playlist in M17, studio designs in M18, studio notices in M19, notifications in M20. compose.prod.yml defaults the server to the same, and deploy.sh refuses
# LOFT_FEATURES_*=false in .env.prod, so the UI is never on in front of a server that 404s.
ARG VITE_FEATURE_STUDIOS=true
ENV VITE_FEATURE_STUDIOS=${VITE_FEATURE_STUDIOS}
ARG VITE_FEATURE_PLAYBACK=true
ENV VITE_FEATURE_PLAYBACK=${VITE_FEATURE_PLAYBACK}
ARG VITE_FEATURE_VOICE=true
ENV VITE_FEATURE_VOICE=${VITE_FEATURE_VOICE}
ARG VITE_FEATURE_PERFORM=true
ENV VITE_FEATURE_PERFORM=${VITE_FEATURE_PERFORM}
# M12 studio management (owner tabs, door photo/plate/intro, regulars, kick, queue policy, photo reports) launched 2026-11-07.
ARG VITE_FEATURE_STUDIO_MGMT=true
ENV VITE_FEATURE_STUDIO_MGMT=${VITE_FEATURE_STUDIO_MGMT}
# M16 friends launched 2026-11-09.
ARG VITE_FEATURE_FRIENDS=true
ENV VITE_FEATURE_FRIENDS=${VITE_FEATURE_FRIENDS}
# M14 bag song library launched 2026-11-07.
ARG VITE_FEATURE_BAG_LIBRARY=true
ENV VITE_FEATURE_BAG_LIBRARY=${VITE_FEATURE_BAG_LIBRARY}
# M17 studio default playlist launched 2026-11-11.
ARG VITE_FEATURE_STUDIO_PLAYLIST=true
ENV VITE_FEATURE_STUDIO_PLAYLIST=${VITE_FEATURE_STUDIO_PLAYLIST}
# M18 studio designs launched 2026-11-11.
ARG VITE_FEATURE_STUDIO_DESIGNS=true
ENV VITE_FEATURE_STUDIO_DESIGNS=${VITE_FEATURE_STUDIO_DESIGNS}
# M19 studio notices launched in code 2026-11-11; deploy is recorded separately.
ARG VITE_FEATURE_STUDIO_NOTICES=true
ENV VITE_FEATURE_STUDIO_NOTICES=${VITE_FEATURE_STUDIO_NOTICES}
# M20 notifications launched in code 2026-11-12; deploy is recorded separately.
ARG VITE_FEATURE_NOTIFICATIONS=true
ENV VITE_FEATURE_NOTIFICATIONS=${VITE_FEATURE_NOTIFICATIONS}
# @loft/protocol's TS code is generated (buf) and must exist before the web build.
RUN corepack pnpm --filter @loft/protocol run generate \
 && corepack pnpm --filter @loft/web run build \
 && corepack pnpm --filter @loft/web run check:production-bundle

FROM nginx:alpine
COPY apps/web/nginx.conf /etc/nginx/conf.d/default.conf
COPY apps/web/nginx/ /etc/nginx/loft/
COPY --from=build /src/apps/web/dist /usr/share/nginx/html
EXPOSE 80
