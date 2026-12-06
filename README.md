# ATLAS OSINT

**Personal, Android-first open-source intelligence workspace.**

ATLAS is intended to bring disciplined public-source collection, evidence management, entity and relationship analysis, event timelines, monitoring, and traceable reporting into one personal mobile workflow.

> "Institutional-grade" describes the rigor of the workflow, provenance, validation, security, and analytical standards. It does not mean access to classified systems or non-public information.

## Scope and operating principles

- Use lawful public information and datasets the user is authorized to access.
- Preserve provenance for every item: provider, source URL, collection time, publication time when available, and source metadata.
- Separate source material, extracted observations, analyst hypotheses, and conclusions.
- Retain uncertainty, conflicting evidence, and review history. Automated extraction is not verification.
- Deduplicate carefully without losing source provenance.
- Keep user workspaces private and account-scoped.
- Make exports and reports traceable to their underlying evidence.

## Planned capabilities

1. **Public-source discovery** — news, academic works, company filings, government publications, and permitted public web sources.
2. **Evidence repository** — canonical URLs, timestamps, content hashes, source metadata, review status, confidence, and corroboration.
3. **Entity resolution** — organizations, companies, public figures, places, aliases, and evidence-backed mentions.
4. **Relationship analysis** — candidate relationships linked to supporting evidence and analyst review.
5. **Event analysis** — event records, timelines, locations, and evidence links.
6. **Monitoring** — watch targets and checks for updates to public sources.
7. **AI-assisted analysis** — cited synthesis, contradiction detection, uncertainty labels, and report drafting.
8. **Android delivery** — mobile-first interface, secure sign-in, private sync, and reproducible APK releases.

## Current status

This repository has just been connected and initialized. The feature list above is the product roadmap, not a claim that those features are already complete.

Existing prototype and backend work must be imported, reviewed, tested, and connected before any capability is described as production-ready. The next engineering milestones are documented in [docs/ROADMAP.md](docs/ROADMAP.md).

## Security and privacy

- Do not bypass authentication, access controls, paywalls, or private systems.
- Do not collect credentials or target private individuals for invasive profiling.
- Minimize personal data and apply retention controls.
- Store API keys, tokens, signing credentials, and secrets only in managed secrets or environment variables; never commit them.
- Enforce account-level authorization on every private endpoint and test cross-account isolation.
- Keep this repository private unless the owner deliberately changes its visibility.

## Development

The exact build and release instructions will be added after the existing application source is imported and its toolchain is verified. Do not assume an APK can be built from this repository yet.

## License

No open-source license has been selected. All rights reserved by default.
