# syntax=docker/dockerfile:1
# 빌드: docker buildx build --platform linux/arm64 -t ember-agent:latest agent
FROM --platform=$BUILDPLATFORM golang:1.24-alpine AS build
ARG TARGETOS TARGETARCH
WORKDIR /src
COPY go.mod ./
RUN go mod download
COPY . .
RUN CGO_ENABLED=0 GOOS=$TARGETOS GOARCH=$TARGETARCH \
    go build -trimpath -ldflags="-s -w" -o /out/ember-agent ./cmd/ember-agent

# Docker는 docker-socket-proxy를 TCP로 거쳐 쓰므로 root가 필요 없다.
# (소켓을 직접 마운트하면 compose에 user: "0"을 넣어야 소켓을 읽을 수 있다)
FROM gcr.io/distroless/static-debian12:nonroot
COPY --from=build /out/ember-agent /ember-agent
ENV EMBER_THERMAL_DIR=/host/thermal
EXPOSE 8787
HEALTHCHECK --interval=30s --timeout=3s CMD ["/ember-agent", "-healthcheck"]
ENTRYPOINT ["/ember-agent"]
