# To the Home — Android

A self-contained Kotlin / Jetpack Compose app showing the next five departures for one saved Île-de-France journey. It defaults to **Transilien J from Asnières-sur-Seine towards Ermont-Eaubonne**.

## Build and run

Use Android Studio with SDK 37 and the project's Gradle JVM (JDK 25). The existing project targets Android 37.

1. Put `PRIM_API_KEY=your-token` in the root `.env` (already ignored), or set the environment variable. Environment takes precedence.
2. Run `./gradlew :app:assembleDebug` (Windows: `./gradlew.bat :app:assembleDebug`).
3. Install `app/build/outputs/apk/debug/app-debug.apk`, or Run from Android Studio.

The token is read at build time. Rebuild after changing it. A missing token produces an explicit error in the app. Enable **Calculator – Generic access (v2 / Navitia)** on the PRIM account for settings search, in addition to the existing next-departure API access.

## Saved journey

Open **Paramètres** from the departure-board header, then the **Mon trajet** summary. Search for a line, choose a departure station or stop, then select a main terminus and tap **Enregistrer** to return to settings. Search covers RER, Transilien, metro, tram, and bus; mode and network distinguish lines with the same number. Searches ignore accents and case.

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

Open **Paramètres**, then **Notifications**. Turn on **Suivre les prochains départs** to start manual monitoring of the saved journey. The switch applies immediately, independently of the journey Save button. Unsaved journey edits never change the monitored route. An automatic session instead presents **Arrêter le suivi**.

- One notification requests Android Live Update promotion throughout monitoring, with minutes remaining to the next usable departure and up to three other departures. The notification center and collapsed Now Bar use native rendering. On the tested Samsung API 37 firmware, the expanded lock-screen card uses one softly rounded charcoal surface, detailed following rows, and **Arrêter**. AOD keeps the complete timetable on black with muted monochrome text and a minute countdown.
- Stale data and temporary refresh failures keep the monitoring session in the Now Bar, with a warning and no unreliable countdown. Fresh data restores timing automatically. Disabling and re-enabling starts a fresh notification session without restarting the app.
- The custom expanded Now Bar uses one undocumented Samsung field. Samsung controls actual promotion; the tested phone still uses its existing developer override. Firmware updates may change this behavior. Other devices retain the native notification. See [hardware findings](docs/notifications.md#hybrid-now-bar-follow-up).
- Tap the notification or expanded card to open the board; **Arrêter**, disabling the manual switch, or dismissing the notification ends the current session. Monitoring continues after closing/removing the app task. Manual sessions end at reboot; automatic sessions persist their work area and deadline for recovery. The old style selector is removed; existing saved style values are ignored.
- Notification permission is requested when enabling. Blocked notifications prevent background monitoring; settings provide links to system notification/promotion controls.
- The foreground service shares the board's data, cooldown and journey-change protection. Native critical text updates at minute boundaries; custom content uses a system chronometer. Local departure/freshness boundaries change the notification without extra network requests. Stale, failed or theoretical data keeps absolute times without a live timer.
- Polling is best effort under Android/Samsung power management. No battery exemption or boarding detection is included.

## Automatic work departure

In **Départ automatique**, select your work location on a native Google map or through native Places search, choose a check time and enter the minutes needed to reach the station. Confirmed edits save immediately. Defaults are 17:00, 10 minutes and a 150 m work area; the map offers 25, 50, 75, 100, 150, 200 and 500 m radii. Enable the weekday switch and complete the contextual permission steps: notifications, precise location, background location (**Allow all the time**), location services and **Alarms & reminders**. The work location summary resolves the street number, street and city through Android’s asynchronous geocoder, with a coordinate fallback offline; successful results stay in memory and are reused while the app process lives. Background location uses a separate native permission request to open the location permission page. Missing access pauses the routine; it does not silently switch to an inaccurate schedule.

- One exact, idle-capable alarm checks presence Monday–Friday in **Europe/Paris**, including public holidays. If away or position cannot be confirmed within the bounded check, skip that day. Enabling after today's chosen time schedules the next weekday. There is no late-arrival watch.
- With the routine enabled, **Démarrer maintenant** runs the same presence check immediately, including before the chosen time, on weekends or after today's check. It starts tracking only inside the saved work area. Checking and active tracking disable the button; failures show a toast and let you retry. Existing manual notification monitoring takes precedence. The saved schedule stays unchanged.
- There are no standing location requests or departure polls between sessions unless the board is visible. The check uses at most 30 seconds of location acquisition; Android may briefly show a quiet verification notification. Departure polling and Live Update promotion start only after presence is confirmed.
- Active sessions request balanced location updates at a 30-second target interval. An exit needs two accurate outside fixes at least 15 seconds apart, beyond the radius plus a 50 m margin. A possible exit triggers a higher-accuracy burst bounded to 30 seconds. Native/OEM location delivery and indoor reception can still introduce delays.
- Presence verification retries an inadequate fix with a bounded 20-second acquisition from available fused, network and GPS providers, waiting for the work area's required accuracy. This avoids immediately rejecting the same coarse fused fix on Samsung. Balanced session tracking also listens to the network provider; GPS stays limited to accuracy bursts unless no balanced provider is available.
- The notification ends the configured number of minutes after the first confirmed outside fix. Returning inside the work area cancels that deadline. Travel minutes alter countdowns only when the optional leave-by setting is enabled and the automatic session is at work. Existing sessions keep the settings snapshot they started with.
- Stop/dismissal ends this session while keeping future checks enabled. Disabling the routine also stops its automatic session. An existing manual session takes precedence and still needs no location access.
- Saved sessions and deadlines recover after process death/reboot; expired deadlines are not restarted, including when recovery is still waiting for a location fix. During a boot, elapsed time protects the walk timer against clock changes. Reboot recovery uses the persisted absolute deadline and revalidates location.
- Notification updates sleep until refresh, countdown, departure or freshness boundaries rather than waking every second. Screen-off updates use cancellable wake-up alarms so AOD's minute text advances while the CPU sleeps; awake updates use coroutine delays. Deep idle can still defer alarms. The 60-second shared departure-request limit remains unchanged.

### Leave-by countdowns

In **Notifications**, enable **Compte à rebours avant de partir** to count down to the latest time to leave work: train departure minus the session’s travel minutes minus a fixed 2-minute buffer. The option defaults to off and remains saved across Stop, departure from work, app restarts and reboot. It can be changed even when no tracking is active and does not start tracking or request permissions.

Scheduled automatic sessions and **Démarrer maintenant** both use it after confirming presence at work. The lock screen leads with a large leave-by countdown beside its train time; AOD keeps the same hierarchy in minutes, and following rows pair train times with left-aligned leave-by minutes. The pill keeps the leave-by minutes even when the first prediction is older than the following trains. Trains whose leave-by time has passed are skipped; if none remain, monitoring continues with an explicit message. Leave-by countdowns are planning estimates from the latest known departure times; old, theoretical or failed updates retain the timers with an explicit refresh warning. Train-departure countdowns outside this mode still require fresh predictions. A confirmed exit restores ordinary train-departure countdowns; returning inside restores leave-by mode. Ordinary manual notification monitoring and the in-app board retain their existing behavior.

### Google Maps setup

1. In your billing-enabled Google Cloud project, enable **Maps SDK for Android** and **Places API (New)**.
2. Create an Android-restricted key for package `com.julien_wff.tothehome` and the signing certificate used by the installed APK. Get certificate SHA-1 values with `./gradlew :app:signingReport`. Restrict API access to the two enabled services.
3. Add `GOOGLE_MAPS_API_KEY=your-key` to the ignored root `.env`, or set that environment variable, then rebuild. No cloud configuration is changed by the app.

The app still builds and supports the board/manual monitoring without this key; location picking shows a configuration-unavailable state. Search uses a native separate Places screen and a session token, then requests only place ID and coordinates (Essentials fields). Maps and Places are used for setup, not regular presence checks. Google-derived coordinates are refreshed after 29 days; expired coordinates are removed on access while their place ID is retained for retry. User-dropped map pins need no Places refresh. Search failures never erase an existing valid location.

The native Maps SDK has unlimited no-cost usage; Autocomplete requests and Place Details Essentials each currently include 10,000 free monthly requests. Allowances are shared with other usage on the billing account. See [Google pricing](https://developers.google.com/maps/billing-and-pricing/pricing), [Places Android autocomplete](https://developers.google.com/maps/documentation/places/android-sdk/place-autocomplete), and [EEA content retention](https://cloud.google.com/terms/maps-platform/eea/maps-service-terms). Location checks run on the device; the app does not store a location history.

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

`ToTheHomeApplication` owns the shared departure coordinator, preferences, notification controller and work-routine controller; `MainActivity` connects retained ViewModels to them. Pure Kotlin routine models handle weekdays, presence uncertainty, exit confirmation and deadlines. DataStore, Android location, exact alarms and Places remain at the Android/data boundary. The departure state carries its journey so the header and data always refer to the same selection. Saved IDs and labels allow startup without a catalogue lookup.

## Verification

`./gradlew :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest`

Instrumentation uses a fixture application for activity/service tests; it never calls PRIM. Notification checks cover native eligibility, Samsung expanded-view timers/actions/contrast, legacy preference persistence, background service continuity, Stop/dismissal and blocked permission.

Routine tests use synthetic Android location fixes to cover presence, confirmed exit, return cancellation, persisted deadlines, Stop races, duplicate checkpoints and expiry with the screen off in forced idle. UI checks cover settings organization, duration validation, light/dark themes and large text. Google integration is opt-in: pass instrumentation arguments `liveMaps=true` and `class=com.julien_wff.tothehome.GoogleWorkPickerTest` to verify real map loading and native search; it makes Google requests but does not save a work location or call PRIM.

Address formatting is covered by `WorkAddressTest`; opt in to its real native-geocoder probe with `liveGeocoder=true`. On an emulator with background location initially revoked, `WorkPermissionFlowTest` with `permissionFlow=true` verifies the direct native location-permission page and a repeat attempt after backing out. This permission test restores the saved routine and grants background location during cleanup; run it only on a test device.

Instrumentation tests cover route filtering, newer departed updates, cancellations, missing/invalid departure predictions, theoretical schedules, freshness, service failure, and the populated/empty/error screens. They use synthetic fixtures and never consume PRIM quota.

Settings tests cover dependent selections, picker retries and cancellation, saving failures, persistence after reopening DataStore, paginated catalogue parsing, exact terminus matching across modes, the full search/save flow, and old responses arriving after journey changes. Test images are synthetic fixtures, not live service evidence.

## Feed reference

The original journey requests PRIM `stop-monitoring`, monitoring reference `STIF:StopArea:SP:43069:`, line `STIF:Line::C01739:`, and terminus `STIF:StopArea:SP:47898:` with its original exact normalized destination-name fallback. These identifiers remain unchanged until an explicit save.

New selections use Navitia `/lines`, `/lines/{id}/stop_areas`, and `/lines/{id}/routes` through the [PRIM v2 gateway](https://prim.iledefrance-mobilites.fr/fr/jeux-de-donnees/idfm-navitia-general-v2), following the [Navitia catalogue contracts](https://doc.navitia.io/#public-transportation-objects-exploration). Monitoring uses the selected commercial stop area (ZdC), an [accepted PRIM monitoring level](https://prim.iledefrance-mobilites.fr/fr/aide-et-contact/documentation/prise-en-main-des-api/prise-en-main-des-api-prochains-passages/structure-des-requetes-parametres-dappel). For exact terminus filtering, [IDFM's relations dataset](https://data.iledefrance-mobilites.fr/explore/dataset/relations/) supplies related ZdA and ArR identifiers, mapped to SIRI `StopArea:SP` and `StopPoint:Q` references. New selections match these references rather than destination names. The same hierarchy identifies the original saved stop and terminus when marking current choices in the catalogue; opening settings never saves those identity updates. Only departure times are used; arrival-only records remain excluded.

[Official PRIM field semantics](https://prim.iledefrance-mobilites.fr/fr/aide-et-contact/documentation/prise-en-main-des-api/prise-en-main-des-api-prochains-passages/prise-en-compte-de-la-reponse) distinguish planned from expected times and cancellation from departure. The feed has a limited prediction window; it is not a complete timetable or traffic incident service.
