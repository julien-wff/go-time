# To the Home — Android

A self-contained Kotlin / Jetpack Compose app showing the next five **Transilien J departures from Asnières-sur-Seine towards Ermont-Eaubonne**.

## Build and run

Use Android Studio with SDK 37 and the project's Gradle JVM (JDK 25). The existing project targets Android 37.

1. Put `PRIM_API_KEY=your-token` in the root `.env` (already ignored), or set the environment variable. Environment takes precedence.
2. Run `./gradlew :app:assembleDebug` (Windows: `./gradlew.bat :app:assembleDebug`).
3. Install `app/build/outputs/apk/debug/app-debug.apk`, or Run from Android Studio.

The token is read at build time. Rebuild after changing it. A missing token produces an explicit error in the app. No login or configuration screen is needed.

**Distribution limit:** this personal build includes the token in its APK, where it can be extracted. Before distributing it, move PRIM authentication behind a server. Do not share the APK with your private token.

## Behavior

- One route, one screen; the next usable train leads, with following trains and cancellations below.
- Paris departure times, countdowns, platforms, mission codes and delay information when available.
- Automatic refresh every 90 seconds **only while the screen is visible**. Manual refresh shares that limit; failures also wait before retrying. No background polling.
- Disappearing past trains, cancelled services retained at their scheduled time, and newest-update deduplication before departed-service filtering.
- Predictions and theoretical times are distinct. Unknown delay is never reported as on time.
- Timing statuses are hidden for source records older than 180 seconds, missing timestamps, future timestamps beyond 60 seconds, or expired delivery validity. No uncertainty label is displayed. This is an application freshness threshold, not a feed guarantee.
- Departure countdowns require fresh, predicted data and a successful refresh. Stale or failed boards retain absolute times but hide countdowns and estimate text; theoretical times never show a live countdown.
- Network failure keeps the last successful board with an explicit warning. Empty data does not imply a stopped service.
- Native dark theme, scrolling, system insets and scalable text.

## Code structure

One Gradle module, with small boundaries rather than speculative feature modules:

| Package | Responsibility |
| --- | --- |
| `domain` | Framework-free departure model and repository contract |
| `data` | HTTPS requests, PRIM/SIRI parsing, route filtering and deduplication |
| `ui` | ViewModel state, foreground refresh scheduling and stateless Compose screen |
| `ui/theme` | Shared light/dark Material colors and typography |

`MainActivity` wires the repository into the retained ViewModel. The UI does not know about JSON, HTTP or credentials. Future features can consume the same repository contract; add modules only when independent features justify them.

## Verification

`./gradlew :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest`

Instrumentation tests cover route filtering, newer departed updates, cancellations, missing/invalid departure predictions, theoretical schedules, freshness, service failure, and the populated/empty/error screens. They use synthetic fixtures and never consume PRIM quota.

## Feed reference

The app requests PRIM `stop-monitoring`, monitoring reference `STIF:StopArea:SP:43069:`, line `STIF:Line::C01739:`, and filters terminus `STIF:StopArea:SP:47898:` with an exact normalized destination-name fallback.

[Official PRIM field semantics](https://prim.iledefrance-mobilites.fr/fr/aide-et-contact/documentation/prise-en-main-des-api/prise-en-main-des-api-prochains-passages/prise-en-compte-de-la-reponse) distinguish planned from expected times and cancellation from departure. The feed has a limited prediction window; it is not a complete timetable or traffic incident service.
