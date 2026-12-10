# MinIO stopped publishing community Docker images (docker.io/minio/minio and quay.io are no longer pullable),
# so the server is built from the official source (github.com/minio/minio, AGPL-3.0). Multi-arch: works on arm64.
ARG GO_VERSION=1.25
FROM golang:${GO_VERSION}-alpine AS build
ARG MINIO_VERSION=latest
RUN apk add --no-cache git && CGO_ENABLED=0 go install -trimpath -ldflags "-s -w" github.com/minio/minio@${MINIO_VERSION}

FROM alpine:3.22
RUN apk add --no-cache ca-certificates curl && adduser -S -H minio && mkdir /data && chown minio /data
COPY --from=build /go/bin/minio /usr/bin/minio
USER minio
EXPOSE 9000 9001
ENTRYPOINT ["minio"]
