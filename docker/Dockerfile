# syntax=docker/dockerfile:1.7

# -----------------------------------------------------------------------------
# Stage 1: build the web bundle
# -----------------------------------------------------------------------------
FROM node:22-alpine AS web

WORKDIR /src

# Build-time registry override so the same Dockerfile works behind a local
# mirror. The default is the public registry for normal CI/deployments.
# npm (not corepack) is used for the pnpm install because corepack ignores
# NPM_CONFIG_REGISTRY / COREPACK_NPM_REGISTRY in some environments.
ARG NPM_REGISTRY=https://registry.npmjs.org/
ENV NPM_CONFIG_REGISTRY=${NPM_REGISTRY}
RUN npm install -g pnpm@11.3.0 --registry=${NPM_REGISTRY} --no-audit --no-fund

COPY package.json pnpm-workspace.yaml pnpm-lock.yaml tsconfig.base.json ./
COPY web/package.json ./web/
COPY shared/package.json ./shared/
RUN pnpm install --frozen-lockfile --registry=${NPM_REGISTRY}

COPY shared/ ./shared/
COPY web/ ./web/

ARG APP_VERSION=dev
ENV APP_VERSION=${APP_VERSION}
RUN pnpm --filter @elaws/web run build

# -----------------------------------------------------------------------------
# Stage 2: build the static Go binary
# -----------------------------------------------------------------------------
FROM golang:1.27-alpine AS gobuild

WORKDIR /src

ARG GOPROXY=https://proxy.golang.org,direct
ARG GOSUMDB=sum.golang.org
ENV CGO_ENABLED=0 GOOS=linux GOPROXY=${GOPROXY} GOSUMDB=${GOSUMDB}

COPY server/go.mod server/go.sum ./
RUN go mod download
COPY server/ ./
RUN go build -trimpath -ldflags="-s -w" -o /out/elaws ./cmd/elaws \
 && mkdir -p /out/storage \
 && touch /out/storage/.keep

# -----------------------------------------------------------------------------
# Stage 3: minimal runtime
#
# gcr.io/distroless is the preferred runtime, but it is not reachable from every
# build environment. `scratch` gives the same properties here: static binary,
# no shell, no package manager, numeric non-root user (65532).
# -----------------------------------------------------------------------------
FROM scratch AS runtime

ARG APP_VERSION=dev

COPY --from=gobuild /etc/ssl/certs/ca-certificates.crt /etc/ssl/certs/ca-certificates.crt
COPY --from=gobuild /out/elaws /app/elaws
COPY --from=web /src/web/dist /app/web/dist
COPY --from=gobuild --chown=65532:65532 /out/storage /app/storage

WORKDIR /app
USER 65532:65532

ENV HOST=0.0.0.0 \
    PORT=3000 \
    TZ=Asia/Tokyo \
    ELAWS_DATA_DIR=/app/storage \
    ELAWS_WEB_DIR=/app/web/dist \
    APP_VERSION=${APP_VERSION}

EXPOSE 3000

HEALTHCHECK --interval=30s --timeout=5s --retries=3 --start-period=15s \
  CMD ["/app/elaws", "healthcheck"]

ENTRYPOINT ["/app/elaws"]
