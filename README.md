# To the Home — Android

A self-contained Kotlin / Jetpack Compose app showing the next five departures for one saved Île-de-France journey. It defaults to **Transilien J from Asnières-sur-Seine towards Ermont-Eaubonne**.

## Build and run

Use Android Studio with SDK 37 and the project's Gradle JVM (JDK 25). The existing project targets Android 37.

1. Put `PRIM_API_KEY=your-token` in the root `.env` (already ignored), or set the environment variable. Environment takes precedence.
2. Run `./gradlew :app:assembleDebug` (Windows: `./gradlew.bat :app:assembleDebug`).
3. Install `app/build/outputs/apk/debug/app-debug.apk`, or Run from Android Studio.

The token is read at build time. Rebuild after changing it. A missing token produces an explicit error in the app. Enable **Calculator – Generic access (v2 / Navitia)** on the PRIM account for settings search, in addition to the existing next-departure API access.

## Saved journey

Open **Paramètres** from the departure-board header. Search for a line, choose a departure station or stop, then select a main terminus and tap **Enregistrer**. Search covers RER, Transilien, metro, tram, and bus; mode and network distinguish lines with the same number. Searches ignore accents and case.

One active journey is saved atomically with Android Preferences DataStore and restored before requesting departures. Until a replacement is saved, the original J journey remains active. Back discards unsaved edits; rotation retains the draft. Changing the line clears its stop and direction, and changing the stop clears its direction.

The direction is an **exact terminus**, not every service traveling the same way. Settings offer the publisher's main route destinations; exhaustive short-turn destinations are outside this version. Live data remains subject to PRIM's coverage and prediction window. Saving a journey does not imply live departures are available for it.

The catalogue is loaded only when its picker is opened and cached for the session. Line lists and stop/direction lists follow pagination. Main termini come from Navitia; the public IDFM stop hierarchy maps them to SIRI destination references. No full timetable download is required.

**Distribution limit:** this personal build includes the token in its APK, where it can be extracted. Before distributing it, move PRIM authentication behind a server. Do not share the APK with your private token.

## Behavior

- One saved journey, with a departure board and settings page; the next usable departure leads, with following departures and cancellations below.
- Paris departure times, countdowns, platforms, mission codes and delay information when available.
- Automatic refresh every 60 seconds **only while the screen is visible**. Manual refresh shares that limit; failures also wait before retrying. The refresh button is hidden during requests and the cooldown. No background polling.
- Disappearing past trains, cancelled services retained at their scheduled time, and newest-update deduplication before departed-service filtering.
- Predictions and theoretical times are distinct. Unknown delay is never reported as on time.
- Timing statuses are hidden for source records older than 180 seconds, missing timestamps, future timestamps beyond 60 seconds, or expired delivery validity. No uncertainty label is displayed. This is an application freshness threshold, not a feed guarantee.
- Departure countdowns require fresh, predicted data and a successful refresh. Stale or failed boards retain absolute times but hide countdowns and estimate text; theoretical times never show a live countdown.
- Network failure keeps the last successful board with an explicit warning. Empty data does not imply a stopped service.
- Native dark theme, scrolling, system insets and scalable text.
- Line selection starts with a transport type, then searches within that type. Station choices retain their city for disambiguation; the board shows only the station name.
- Saving a replacement clears the old board, rejects late results from the previous journey, and fetches the new journey immediately, starting a new 60-second cooldown.

## Code structure

One Gradle module, with small boundaries rather than speculative feature modules:

| Package | Responsibility |
| --- | --- |
| `domain` | Journey/transit/departure models and repository contracts |
| `data` | HTTPS requests, PRIM/Navitia catalogue, SIRI parsing, identifier mapping and DataStore persistence |
| `ui` | Retained ViewModels, searchable settings pickers, navigation and foreground refresh scheduling |
| `ui/theme` | Shared light/dark Material colors and typography |

`MainActivity` wires the repositories into retained ViewModels. The UI does not know about JSON, HTTP or credentials. The departure state carries its journey so the header and data always refer to the same selection. Saved IDs and labels allow startup without a catalogue lookup.

## Verification

`./gradlew :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest`

Instrumentation tests cover route filtering, newer departed updates, cancellations, missing/invalid departure predictions, theoretical schedules, freshness, service failure, and the populated/empty/error screens. They use synthetic fixtures and never consume PRIM quota.

Settings tests cover dependent selections, picker retries and cancellation, saving failures, persistence after reopening DataStore, paginated catalogue parsing, exact terminus matching across modes, the full search/save flow, and old responses arriving after journey changes. Test images are synthetic fixtures, not live service evidence.

## Feed reference

The original journey requests PRIM `stop-monitoring`, monitoring reference `STIF:StopArea:SP:43069:`, line `STIF:Line::C01739:`, and terminus `STIF:StopArea:SP:47898:` with its original exact normalized destination-name fallback. These identifiers remain unchanged until an explicit save.

New selections use Navitia `/lines`, `/lines/{id}/stop_areas`, and `/lines/{id}/routes` through the [PRIM v2 gateway](https://prim.iledefrance-mobilites.fr/fr/jeux-de-donnees/idfm-navitia-general-v2), following the [Navitia catalogue contracts](https://doc.navitia.io/#public-transportation-objects-exploration). Monitoring uses the selected commercial stop area (ZdC), an [accepted PRIM monitoring level](https://prim.iledefrance-mobilites.fr/fr/aide-et-contact/documentation/prise-en-main-des-api/prise-en-main-des-api-prochains-passages/structure-des-requetes-parametres-dappel). For exact terminus filtering, [IDFM's relations dataset](https://data.iledefrance-mobilites.fr/explore/dataset/relations/) supplies related ZdA and ArR identifiers, mapped to SIRI `StopArea:SP` and `StopPoint:Q` references. New selections match these references rather than destination names. The same hierarchy identifies the original saved stop and terminus when marking current choices in the catalogue; opening settings never saves those identity updates. Only departure times are used; arrival-only records remain excluded.

[Official PRIM field semantics](https://prim.iledefrance-mobilites.fr/fr/aide-et-contact/documentation/prise-en-main-des-api/prise-en-main-des-api-prochains-passages/prise-en-compte-de-la-reponse) distinguish planned from expected times and cancellation from departure. The feed has a limited prediction window; it is not a complete timetable or traffic incident service.
