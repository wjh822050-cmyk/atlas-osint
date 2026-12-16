# Real-news impact-rating calibration

Last labeled: 2026-12-15

## Purpose

`app/src/test/resources/impact-rating/real-news-cases.json` contains 18 real news reports with human-assigned event status and impact levels. These cases are separate from the 34 frozen synthetic acceptance cases.

The labels describe the **documented impact at the time the source article was published**, not what later happened. In particular, trade agreements, legislative proposals, policy blueprints, forecasts and threats remain `not_yet_realized` when the report does not establish an implemented consequence.

## Label rubric

- **Level 1**: a bounded, short-lived or low-impact event with no evidence of wider service or system disruption.
- **Level 2**: a localized, single-city, single-company or single-country institutional/economic effect; meaningful but contained.
- **Level 3**: a national multi-sector disruption or a consequential cross-border legal/policy event.
- **Level 4**: severe disruption to cross-border critical systems, such as multi-country energy supply or trade.
- **Level 5**: reserved for confirmed catastrophic global-system breakdown. No case in this 17-report sample met that strict threshold; do not invent one merely to populate the level.

## Annotation rules

- Labels were assigned from source facts and the rubric before comparing them with engine output.
- A mismatch must be investigated in the rule engine or evidence extraction. Do not edit the human label merely to make a test pass.
- Each case records its source, publication date, paraphrased facts, expected status, expected level and rationale.
- The fixture uses short paraphrases rather than reproducing article text.
- The sample is useful for regression and error discovery, but 18 reports are not a statistically representative estimate of global accuracy.

## Current limitations

- The sample covers levels 1–5. RN-018 uses a WHO Review Committee report dated 4 August 2023 as a level-5 global public-health impact case.
- It is a small initial calibration set. Expand it across more languages, regions, publishers, event types and time periods before treating its match rate as a production accuracy metric.
- Some source pages may later change or become inaccessible; the saved paraphrases and publication dates preserve the labeled evidence used by the test.
