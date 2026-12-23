# ATLAS OSINT

ATLAS OSINT is an Android app for collecting and following public information selected by explicit intelligence requirements.

## NTD collection scope

NTD is treated as a source, not as a target for indiscriminate full-site archiving. The collector stores only items with a relevant topical signal in these requirement areas:

- CCP leadership, party politics, and political decision-making
- Chinese government policy and governance
- Chinese military, defence, and national security
- Social stability, protests, and major social incidents
- Chinese economy, finance, and systemic risks
- Chinese foreign policy, diplomacy, and external strategy
- Human rights, judiciary, political repression, and social control
- Taiwan Strait and cross-strait security

Interviews, investigations, commentary, and other formats are eligible only when their title or available description contains a relevant signal. Entertainment, celebrity news, ordinary lifestyle content, and unrelated culture or leisure programming are not collected as routine items.

The current implementation uses a transparent multilingual keyword ruleset. It is a first-pass relevance gate, not a claim of full semantic understanding: relevant material with no matching title/description terms can be missed, and ambiguous matches can be included. Full article body is used where the source API provides it.

## Sources and limitations

- NTD language-site endpoints are queried through public REST/RSS interfaces where available.
- NTD YouTube feeds are checked for recent uploads on the configured channels.
- Items are deduplicated and sorted by publication time.
- Sitemap-only URLs are not stored as intelligence items because a URL slug alone is insufficient evidence of relevance.
- Source endpoint access, language coverage, platform identity, and historical depth are best-effort and must be validated independently. This is not a full archive of NTD or its social/video platforms.
- Previously collected items remain locally available.

## Build

The GitHub Actions workflow builds and verifies the debug APK on pushes to `main`, pull requests, and manual dispatch.


### Timeline refresh and source cleanup

- Timeline refresh is user-triggered only. Opening the app reads the local saved timeline and does not start network collection.
- Automatic periodic refresh and its background job have been removed.
- The previous X/Twitter accounts, RSS mirror requests, timeline labels, and saved X timeline data have been removed.
- NTD article and video collection run concurrently when the user taps **手动刷新**, reducing sequential wait time while keeping network work off the UI thread.
