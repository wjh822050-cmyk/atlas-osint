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
