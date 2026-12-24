# ATLAS OSINT

ATLAS OSINT collects public information from official Ministry of Commerce of the People's Republic of China (MOFCOM) web properties.

## MOFCOM collection

- Direct HTTP/HTML collection; no RSSHub dependency.
- Government information disclosure: policy releases, policy interpretation, policy graphics, work notices, statistical releases, regulations, public consultation and trade bulletins.
- MOFCOM Open Data portal: main catalogue, all four data-type filters, all six subject filters, data-map/index pages and discovered catalogue detail records.
- Business Data Center: domestic trade, goods trade, services trade, foreign investment, investment cooperation, country statistics, macro indicators and statistical information pages.
- Commodity-price portal and official MOFCOM subdomains discovered from the above entry points.
- Breadth-first discovery of official same-domain article, catalogue and statistics links, with duplicate removal and newest-first timeline ordering.
- Manual refresh only. Page fetches run off the UI thread and report pages visited and failures.

## Scope and limitations

This is a broad official-site crawler, not a claim that every MOFCOM record or every file behind every catalogue entry is already mirrored. Some catalogue downloads and API datasets are dynamically exposed by the portal and require their own verified endpoint adapters; links to such records are surfaced where discoverable. The crawler currently scans up to 480 official pages per manual refresh to avoid unbounded navigation loops. Access restrictions, unavailable pages, dynamic endpoints, historical archives, and external third-party sites are not represented as successfully collected.

## Build

GitHub Actions runs unit tests and builds the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
