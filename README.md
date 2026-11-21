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
- A shared 60-second refresh limit while the departure screen is visible or notification monitoring is enabled. Manual refresh and failures share the cooldown. With monitoring off, closing the board stops automatic polling.
- Disappearing past trains, cancelled services retained at their scheduled time, and newest-update deduplication before departed-service filtering.
- Predictions and theoretical times are distinct. Unknown delay is never reported as on time.
- Timing statuses are hidden for source records older than 180 seconds, missing timestamps, future timestamps beyond 60 seconds, or expired delivery validity. No uncertainty label is displayed. This is an application freshness threshold, not a feed guarantee.
- Departure countdowns require fresh, predicted data and a successful refresh. Stale or failed boards retain absolute times but hide countdowns and estimate text; theoretical times never show a live countdown.
- Network failure keeps the last successful board with an explicit warning. Empty data does not imply a stopped service.
- Native dark theme, scrolling, system insets and scalable text.
- Line selection starts with a transport type, then searches within that type. Station choices retain their city for disambiguation; the board shows only the station name.
- Saving a replacement clears the old board, rejects late results from the previous journey, and fetches the new journey immediately, starting a new 60-second cooldown.

## Departure notifications

Open **Paramètres**, then **Notifications de départ**. Turn on **Suivre les prochains départs** to start monitoring the saved journey. The switch applies immediately, independently of the journey Save button. Unsaved journey edits never change the monitored route.

- One notification requests Android Live Update promotion throughout monitoring, with minutes remaining to the next usable departure and up to three other departures. The notification center and collapsed Now Bar use native rendering. On the tested Samsung API 37 firmware, the expanded lock-screen card uses one softly rounded charcoal surface, detailed following rows, and **Arrêter**. AOD keeps the complete timetable on black with muted monochrome text and a minute countdown.
- Stale data and temporary refresh failures keep the monitoring session in the Now Bar, with a warning and no unreliable countdown. Fresh data restores timing automatically. Disabling and re-enabling starts a fresh notification session without restarting the app.
- The custom expanded Now Bar uses one undocumented Samsung field. Samsung controls actual promotion; the tested phone still uses its existing developer override. Firmware updates may change this behavior. Other devices retain the native notification. See [hardware findings](docs/notifications.md#hybrid-now-bar-follow-up).
- Tap the notification or expanded card to open the board; **Arrêter**, disabling the switch, or dismissing the notification ends monitoring. Monitoring continues after closing/removing the app task and ends at reboot; it never auto-starts after boot. The old style selector is removed; existing saved style values are ignored without clearing the journey or monitoring session.
- Notification permission is requested when enabling. Blocked notifications prevent background monitoring; settings provide links to system notification/promotion controls.
- The foreground service shares the board's data, cooldown and journey-change protection. Native critical text updates at minute boundaries; custom content uses a system chronometer. Local departure/freshness boundaries change the notification without extra network requests. Stale, failed or theoretical data keeps absolute times without a live timer.
- Polling is best effort under Android/Samsung power management. No battery exemption, location detection, walking-time subtraction or boarding detection is included.

See [notification research and Samsung acceptance steps](docs/notifications.md) for APIs, platform restrictions and the foreground-service rationale. The current personal build declares the `specialUse` foreground-service type for explicit departure monitoring; a Play release requires review of that declaration.

## Code structure

One Gradle module, with small boundaries rather than speculative feature modules:

| Package | Responsibility |
| --- | --- |
| `domain` | Journey/transit/departure models and repository contracts |
| `data` | HTTPS requests, PRIM/Navitia catalogue, SIRI parsing, identifier mapping and DataStore persistence |
| `ui` | Retained ViewModels, searchable settings pickers, immediate notification controls and navigation |
| `notifications` | Foreground monitoring service, native notification with a Samsung expanded Now Bar view, and notification lifecycle |
| `ui/theme` | Shared light/dark Material colors and typography |

`ToTheHomeApplication` owns the shared departure coordinator, saved preferences and notification controller; `MainActivity` connects retained ViewModels to them. The UI does not know about JSON, HTTP or credentials. The departure state carries its journey so the header and data always refer to the same selection. Saved IDs and labels allow startup without a catalogue lookup.

## Verification

`./gradlew :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest`

Instrumentation uses a fixture application for activity/service tests; it never calls PRIM. Notification checks cover native eligibility, Samsung expanded-view timers/actions/contrast, legacy preference persistence, background service continuity, Stop/dismissal and blocked permission.

Instrumentation tests cover route filtering, newer departed updates, cancellations, missing/invalid departure predictions, theoretical schedules, freshness, service failure, and the populated/empty/error screens. They use synthetic fixtures and never consume PRIM quota.

Settings tests cover dependent selections, picker retries and cancellation, saving failures, persistence after reopening DataStore, paginated catalogue parsing, exact terminus matching across modes, the full search/save flow, and old responses arriving after journey changes. Test images are synthetic fixtures, not live service evidence.

## Feed reference

The original journey requests PRIM `stop-monitoring`, monitoring reference `STIF:StopArea:SP:43069:`, line `STIF:Line::C01739:`, and terminus `STIF:StopArea:SP:47898:` with its original exact normalized destination-name fallback. These identifiers remain unchanged until an explicit save.

New selections use Navitia `/lines`, `/lines/{id}/stop_areas`, and `/lines/{id}/routes` through the [PRIM v2 gateway](https://prim.iledefrance-mobilites.fr/fr/jeux-de-donnees/idfm-navitia-general-v2), following the [Navitia catalogue contracts](https://doc.navitia.io/#public-transportation-objects-exploration). Monitoring uses the selected commercial stop area (ZdC), an [accepted PRIM monitoring level](https://prim.iledefrance-mobilites.fr/fr/aide-et-contact/documentation/prise-en-main-des-api/prise-en-main-des-api-prochains-passages/structure-des-requetes-parametres-dappel). For exact terminus filtering, [IDFM's relations dataset](https://data.iledefrance-mobilites.fr/explore/dataset/relations/) supplies related ZdA and ArR identifiers, mapped to SIRI `StopArea:SP` and `StopPoint:Q` references. New selections match these references rather than destination names. The same hierarchy identifies the original saved stop and terminus when marking current choices in the catalogue; opening settings never saves those identity updates. Only departure times are used; arrival-only records remain excluded.

[Official PRIM field semantics](https://prim.iledefrance-mobilites.fr/fr/aide-et-contact/documentation/prise-en-main-des-api/prise-en-main-des-api-prochains-passages/prise-en-compte-de-la-reponse) distinguish planned from expected times and cancellation from departure. The feed has a limited prediction window; it is not a complete timetable or traffic incident service.
