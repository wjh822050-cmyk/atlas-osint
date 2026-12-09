# ATLAS OSINT Cloud News Archive

This directory contains the Cloudflare Worker + D1 service for archiving the VOA Chinese RSS feed independently of the Android app.

## What it does

- A Cloudflare Cron Trigger polls the VOA Chinese RSS feed every five minutes.
- Each discovered article is upserted into D1 using a stable ID derived from its feed GUID or URL, so repeated polls do not create duplicate articles.
- Articles are assigned the same initial multi-category rules as the Android prototype and can appear in more than one category.
- The Android app will read category counts and paginated article lists through the public read-only API.
- Historical articles remain in D1 when they disappear from the RSS feed. The phone does not need to store the archive.

## Important scope limitation

The VOA RSS endpoint currently exposes only a rolling feed, not the publisher's entire historical archive. The first scheduled run can archive only the entries present in that feed at that moment. From deployment onward, the Worker archives newly observed entries on each poll. It cannot reconstruct older articles that the RSS endpoint no longer exposes. Full historical backfill would require a separate accessible VOA archive/search source.

This service archives RSS metadata (headline, link, publication date, summary, categories), not copyrighted full article text. Opening an article uses its original VOA link.

## Deploy

1. Create a Cloudflare account and open Workers & Pages.
2. Create a D1 database named `atlas-osint-news`.
3. Copy the database ID into `wrangler.toml`, replacing `REPLACE_WITH_CLOUDFLARE_D1_DATABASE_ID`.
4. From this `cloudflare/` directory, apply the migration with `npx wrangler d1 migrations apply atlas-osint-news --remote`.
5. Deploy the Worker with `npx wrangler deploy`.
6. In Cloudflare, confirm the Cron Trigger is active. The first scheduled execution archives the entries currently present in the RSS feed.

## API

- `GET /health` — service health.
- `GET /api/categories` — available category names and article counts.
- `GET /api/articles?category=政治&limit=30&offset=0` — category-filtered, paginated archived articles.

The read API is public and read-only. Ingestion is performed by the scheduled Worker, not by an unauthenticated public write endpoint.

## Retention and cost

No archive can honestly be described as guaranteed permanent or zero-cost. D1 storage and Worker execution are subject to Cloudflare account quotas, plan terms, and service availability. Monitor usage and keep periodic exports/backups if the archive becomes important.
