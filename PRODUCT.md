# To the Home

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Personal commuting use: checking the next train while preparing to leave or standing at the station. Fast scanning and readable outdoor contrast take priority.

## Product Purpose

Show the next five departures for one saved Île-de-France journey on an immediately readable screen, defaulting to Transilien J from Asnières-sur-Seine towards Ermont-Eaubonne. Help the user decide when to leave and which departure to take.

## Operating Context

One familiar, saved journey. It defaults to Transilien J from Asnières-sur-Seine towards Ermont-Eaubonne. The user checks the next usable departure, its time and platform when available, then compares following departures. Settings can replace this journey with a line, station or stop, and exact main terminus across Île-de-France transit modes. Departure times use Europe/Paris.

## Capabilities and Constraints

- Native Android app using Kotlin and Jetpack Compose. The existing project compiles against, targets and requires SDK 37.
- A departures screen and a native settings page with searchable line, station/stop and main-terminus pickers. One active journey is persisted with Preferences DataStore. No account. Optional departure monitoring uses one native Live Update with a custom expanded Now Bar card on the tested Samsung API 37 firmware.
- Saving explicitly replaces the active journey. Until then the previous journey stays active. Back discards the draft; rotation retains it. Main termini are offered; exhaustive short-turn destinations are outside this version.
- The PRIM Navitia catalogue covers all requested modes; live departure coverage is partial. The stop hierarchy bridges catalogue and SIRI identifiers. A missing live response must not imply the service is stopped.
- Android calls PRIM directly with its own network client and parser. This is a personal build; the current embedded-token approach is not suitable for distributing a private credential (see `README.md`).
- Automatic refresh every 60 seconds while the board is visible or a manual/automatic notification session is active. Manual refresh and retries share the coordinator and limit; saving a different journey fetches immediately and restarts the cooldown. Monitoring continues after closing the app. Manual sessions end at reboot; automatic sessions persist their work-area snapshot and expiry for recovery.
- Cancellation, theoretical times and unavailable delays must remain distinguishable. Never infer zero delay from missing information.
- Old data must not imply current timing certainty: stale timing statuses, departure countdowns and estimate text are hidden. Train-departure countdown text requires a fresh prediction; theoretical times have no live departure countdown. Leave-by mode instead retains explicitly labeled planning countdowns from the last known times, with a warning when the input is old, theoretical or a refresh failed. The current interface intentionally omits uncertainty labels; request failures retain absolute departure times with an explicit warning and hide live timing claims.
- Empty results are not evidence of a stopped service. The feed is a limited prediction window, not a complete timetable or traffic incident service.
- The notification requests system Live Update/Now Bar promotion throughout the user-started monitoring session; Samsung controls availability. Temporary unavailable/stale data keeps monitoring visible with a warning and hides unreliable timing. The collapsed capsule and notification center remain native. An undocumented Samsung field supplies only the expanded lock-screen card, preserving Android promotion eligibility. The expanded AOD card retains all departures with black/monochrome styling and a minute countdown. This is verified on the owner's phone with its existing developer override, not a public Samsung compatibility contract. Monitoring applies immediately to the saved journey, independently of draft journey edits.
- Optional automatic departure checks presence at a saved work location once each weekday at the selected Paris time. A native Google Maps picker and Places search set the work area. If present, monitoring continues until leaving that area plus the station-travel duration; returning cancels expiry. Away/unknown checks skip the day. No location monitoring runs between sessions. Exact alarms, precise/background location and notification access are required. Travel duration controls notification lifetime and, with the persistent leave-by setting enabled, countdowns while an automatic session is at work. Leave-by time subtracts travel duration and a fixed 2-minute margin from each train departure; confirmed exit restores departure countdowns. Ordinary manual tracking keeps departure countdowns. There is no boarding detection. Background behavior remains subject to Android power management.
- With the routine enabled and no monitoring active, Settings can start the same presence check immediately, regardless of the scheduled time, weekday or an earlier check. Tracking starts only after confirming presence inside the work area; outside/unknown results allow a manual retry. The saved schedule is retained.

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
- Refresh only while viewing the board or monitoring departures through a manual session or the user's saved routine, within the shared request limit. Notification countdowns require the same fresh predictions as the board. Keep location work bounded to the daily check and active automatic session.
- Keep the board header, filters and persisted journey consistent; never show an old journey's results under a new heading.

## Accessibility & Inclusion

Prioritize quick reading and outdoor contrast. Preserve scalable text, scrolling, safe system insets, native dark theme and status information expressed in words rather than color alone.
