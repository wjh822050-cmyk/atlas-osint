# ATLAS OSINT

ATLAS OSINT is a personal public-information collection foundation.

## Current source coverage

- Ministry of Commerce of the People's Republic of China: policy releases, foreign-trade administration, fair-trade matters, foreign-investment administration, overseas economic cooperation, government disclosures, routine releases, spokesperson statements, department-level briefings, press conferences, and statistical information listings.
- 12 official entry points are checked only when the user taps manual refresh.
- The collector extracts listing-page article titles, dates, summaries, and original links. The statistics portal is currently treated as an information-listing entry; its underlying statistical tables are not yet ingested as structured datasets.
- Results are deduplicated by article URL and sorted by publication time.

## Source exclusions

- CNN has been removed from the configured sources and collection dispatch.

## United Nations public-source integration

- Chinese UN website discovery: news, events, site index, documents, General Assembly, Security Council, ECOSOC, library/research, media resources, official social-media directory, and RSS directory.
- UN News: public RSS feeds for Chinese, English, French, Spanish, Russian, Arabic, Portuguese, Swahili, and Hindi editions.
- UN Digital Library: documented OAI-PMH metadata harvesting, using the advertised `oai_dc` format, a recent 60-day window, and bounded resumption-token pagination.
- UNdata: SDMX dataflow catalogue discovery. Individual statistical observations still require each dataflow's structure and dimension query.
- The app retains public metadata and original URLs only. This is not a full mirror of every historical UN record, every UN-system agency website, or every dataset observation; no login, paywall, or access-control bypass is performed.

## Build

GitHub Actions builds the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.

## Universal public-source interface discovery (0.39.0)

- User-supplied HTTP/HTTPS website URLs are accepted as source entry points; automatic mode now parses HTML pages instead of incorrectly skipping HTML responses.
- Automatic mode extracts JSON-LD structured metadata and discovers publicly advertised RSS/Atom/XML/JSON feeds and sitemap links from HTML `link` and `a` elements.
- It also checks common same-site feed/sitemap paths and sitemap declarations in `robots.txt`, then parses discovered endpoints through the existing unified parser.
- Discovery is bounded to at most 8 extra endpoints per submitted website, with per-request timeouts and result caps. Explicitly advertised external public feeds are eligible.
- Existing parsers cover RSS/Atom/RDF/Sitemap, JSON/API, JSONL/NDJSON, XML, HTML, CSV/TSV, GeoJSON, KML, ICS, and plain text.
- This is a universal adapter foundation, not a guarantee that every website is fully extractable. JavaScript-only sites, authenticated/private content, paywalls, anti-bot challenges, binary documents, and undocumented APIs require separate permitted handling.


## Configurable universal interface adapters (0.41.0)

- A source can now be configured with an HTTP method (GET, POST, HEAD, OPTIONS; write-capable PUT/DELETE are deliberately excluded), custom request headers, and an optional request body. Existing saved sources remain compatible and default to GET.
- Dedicated interface modes include website/HTML discovery, RSS/Atom, REST/JSON, GraphQL-over-HTTP, OData/JSON, SOAP/XML, JSONL/NDJSON, XML, Sitemap, CSV/TSV, GeoJSON, KML, iCalendar, and bounded Server-Sent Events snapshots.
- GraphQL and other POST APIs can be configured by supplying the endpoint, request headers, and JSON/XML request body. Authentication headers are user-supplied and remain in the app's local preferences; never paste credentials into public issue reports.
- HTML discovery also indexes links to public PDF, Office, EPUB, CSV, GeoJSON, KML, and ICS files. This release extracts text from PDFs (up to 40 pages), DOCX/XLSX/PPTX, ODT/ODS/ODP, and EPUB with bounded download and extraction sizes. Scanned PDFs still need OCR; legacy binary DOC/XLS/PPT are not extracted.
- SSE collection reads a bounded snapshot rather than holding an unbounded live connection open.
- These adapters cover common public HTTP interface patterns, not every protocol or every website. WebSocket, authenticated browser sessions, legacy binary Office formats, OCR, undocumented API schemas, and service-specific cursor schemes still need dedicated adapters. Access controls are not bypassed.


## Full-format ingestion expansion (0.41.0)

- **JavaScript websites:** an explicit JS-rendered website mode uses Android WebView to wait for the DOM and extract rendered HTML/text and links. It is opt-in per source; JavaScript is not enabled for ordinary HTTP collection. File/content access is disabled, mixed content is blocked, third-party cookies are disabled, and main-frame navigation is restricted to the configured host.
- **Document text:** PDF text extraction uses the Android port of PDFBox. DOCX, XLSX, PPTX, ODT, ODS, ODP, and EPUB text is extracted from their ZIP/XML/HTML payloads. Downloads are capped at 20 MB; PDF extraction is capped at 40 pages. Image-only scanned PDFs need OCR and are identified as such.
- **Structured downloadable files:** direct CSV/TSV, JSON/JSONL, XML/RSS/Atom, GeoJSON, KML, ICS, and TXT links are parsed instead of merely indexed.
- **API pagination:** follows explicit JSON next-page fields and Atom/XML `rel=next` links, up to 8 total pages and 3,000 collected records. Pagination is same-host only and bounded by response size/timeouts.
- **Credential storage:** custom request headers and request bodies are encrypted at rest with Android Keystore AES-GCM. Existing older plain-text saved values are read for backward compatibility and become encrypted on the next save.
- **Read-only safety:** supported HTTP methods are GET, POST, HEAD, and OPTIONS. PUT and DELETE are intentionally not offered. POST is available for read-only query APIs such as GraphQL; the app does not infer whether a remote POST endpoint mutates data, so users must only configure endpoints intended for retrieval.
- **Remaining limits:** WebSocket, browser login sessions, OCR, old binary DOC/XLS/PPT, proprietary binary formats, undocumented API schemas, and service-specific cursor pagination still require dedicated work. The app does not bypass access controls, paywalls, CAPTCHAs, or authentication.
