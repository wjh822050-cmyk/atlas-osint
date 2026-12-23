# ATLAS OSINT

ATLAS OSINT is being rebuilt as an autonomous public-information platform with a cloud collection backend and Android client.

## Current repository state

- Android app shell retained.
- Initial cloud runtime is in `cloud/`.
- The cloud runtime runs independently of the phone, discovers RSS/Atom feeds and sitemap links from bootstrap public websites, collects feed items on a schedule, and persists source/article records.
- Docker Compose deployment and a cloud-backend CI workflow are included.

## Cloud deployment

See [cloud/README.md](cloud/README.md). The service is provider-neutral and intended for a Linux VPS. A TLS reverse proxy and authentication must be configured before public exposure.

This is an integrated foundation, not a claim that every public source or platform is already covered. Coverage will expand through tested connectors and discovery adapters.
