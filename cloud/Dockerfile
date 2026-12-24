FROM golang:1.23-alpine AS build
WORKDIR /src
COPY go.mod ./
RUN go mod download
COPY . .
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/atlas-cloud .

FROM alpine:3.22
RUN adduser -D -u 10001 atlas
WORKDIR /app
COPY --from=build /out/atlas-cloud /app/atlas-cloud
COPY seeds.json /app/seeds.json
RUN mkdir -p /data && chown -R atlas:atlas /data /app
USER atlas
ENV ATLAS_DATA_DIR=/data
EXPOSE 8080
ENTRYPOINT ["/app/atlas-cloud"]
