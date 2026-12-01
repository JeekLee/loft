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
# Launched features are unconditional; no launch build arguments are required.
# @loft/protocol's TS code is generated (buf) and must exist before the web build.
RUN corepack pnpm --filter @loft/protocol run generate \
 && corepack pnpm --filter @loft/web run build \
 && corepack pnpm --filter @loft/web run check:production-bundle

FROM nginx:alpine
COPY apps/web/nginx.conf /etc/nginx/conf.d/default.conf
COPY apps/web/nginx/ /etc/nginx/loft/
ARG LOFT_STORAGE_OCI_NAMESPACE=example-namespace
ARG LOFT_STORAGE_OCI_REGION=ap-chuncheon-1
RUN echo "$LOFT_STORAGE_OCI_NAMESPACE" | grep -Eq "^[a-zA-Z0-9-]+$" \
 && echo "$LOFT_STORAGE_OCI_REGION" | grep -Eq "^[a-z0-9-]+$" \
 && sed -i "s/example-namespace.objectstorage.ap-chuncheon-1/${LOFT_STORAGE_OCI_NAMESPACE}.objectstorage.${LOFT_STORAGE_OCI_REGION}/g" /etc/nginx/loft/security-headers.conf
COPY --from=build /src/apps/web/dist /usr/share/nginx/html
EXPOSE 80
