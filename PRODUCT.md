# To the Home

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Personal commuting use: checking the next train while preparing to leave or standing at the station. Fast scanning and readable outdoor contrast take priority.

## Product Purpose

Show the next five Transilien J departures from Asnières-sur-Seine towards Ermont-Eaubonne on one immediately readable screen. Help the user decide when to leave and which departure to take.

## Operating Context

One familiar, fixed journey. The user checks the next usable departure, its time and platform, then compares following departures. Departure times use Europe/Paris.

## Capabilities and Constraints

- Native Android app using Kotlin and Jetpack Compose. The existing project compiles against, targets and requires SDK 37.
- One departures screen; no station picker, account, navigation or notifications in this version.
- Android calls PRIM directly with its own network client and parser. This is a personal build; the current embedded-token approach is not suitable for distributing a private credential (see `README.md`).
- Automatic refresh every 90 seconds while the screen is visible. Manual refresh and retries share that limit; no background polling.
- Cancellation, theoretical times and unavailable delays must remain distinguishable. Never infer zero delay from missing information.
- Old data must not imply current timing certainty: stale timing statuses, departure countdowns and estimate text are hidden. Countdown text requires a fresh prediction; theoretical times have no live countdown. The current interface intentionally omits uncertainty labels; request failures retain absolute departure times with an explicit warning and hide live timing claims.
- Empty results are not evidence of a stopped service. The feed is a limited prediction window, not a complete timetable or traffic incident service.

## Brand Commitments

The existing product name is To the Home.

## Evidence on Hand

- `README.md`: setup, current behavior, feed identifiers and limitations.
- `app/src/main/`: current native implementation and app assets.
- `app/src/androidTest/`: synthetic feed fixtures and screen checks; these are test data, not live service evidence.
- `artifacts/`: existing emulator captures and verification logs; their freshness must be checked before using them to assess a future change.

## Product Principles

- Make the next usable departure immediately readable.
- Preserve the focused workflow for one familiar journey.
- Keep timing claims honest when predictions, delays or fresh data are unavailable.
- Refresh only while the user is viewing the screen, within the shared request limit.

## Accessibility & Inclusion

Prioritize quick reading and outdoor contrast. Preserve scalable text, scrolling, safe system insets, native dark theme and status information expressed in words rather than color alone.
