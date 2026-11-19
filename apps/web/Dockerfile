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
# Voice/perform/messages/events and the independent neon switch default on. Set them here: .dockerignore excludes .env.*,
# so apps/web/.env.production cannot configure this image. compose.prod.yml matches these defaults;
# deploy.sh requires the launched gates on; neon alone may be switched off with the server env (infra/README.md).
ARG VITE_FEATURE_VOICE=true
ENV VITE_FEATURE_VOICE=${VITE_FEATURE_VOICE}
ARG VITE_FEATURE_PERFORM=true
ENV VITE_FEATURE_PERFORM=${VITE_FEATURE_PERFORM}
ARG VITE_FEATURE_STUDIO_EVENTS=true
ENV VITE_FEATURE_STUDIO_EVENTS=${VITE_FEATURE_STUDIO_EVENTS}
ARG VITE_FEATURE_STUDIO_NEON=true
ENV VITE_FEATURE_STUDIO_NEON=${VITE_FEATURE_STUDIO_NEON}
ARG VITE_FEATURE_MESSAGES=true
ENV VITE_FEATURE_MESSAGES=${VITE_FEATURE_MESSAGES}
# @loft/protocol's TS code is generated (buf) and must exist before the web build.
RUN corepack pnpm --filter @loft/protocol run generate \
 && corepack pnpm --filter @loft/web run build \
 && corepack pnpm --filter @loft/web run check:production-bundle

FROM nginx:alpine
COPY apps/web/nginx.conf /etc/nginx/conf.d/default.conf
COPY apps/web/nginx/ /etc/nginx/loft/
COPY --from=build /src/apps/web/dist /usr/share/nginx/html
EXPOSE 80
