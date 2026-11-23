# Departure notifications: platform research and device acceptance

Verified against primary sources on **2026-11-21**. The project already uses `compileSdk`, `minSdk`, and `targetSdk` **37**; this feature does not require an SDK upgrade.

## Native notification and Samsung surfaces

Samsung's **Now Bar** presents ongoing activity on the lock screen, status bar, and notification panel. **Now Brief** is the separate AI briefing feature. Google announced Android Live Updates integration with Samsung Now Bar. No public One UI 9-specific notification SDK or contract guaranteeing promotion of arbitrary third-party apps was verified in this research. OEM rendering and eligibility remain device-dependent. [Samsung setup guide](https://www.samsung.com/us/support/answer/ANS10004605/), [Google's Android 16 announcement](https://blog.google/products-and-platforms/platforms/android/android-16/).

The app posts one notification ID with different presentations by surface:

| Surface | Implementation | Platform expectation |
| --- | --- | --- |
| Notification center / collapsed Now Bar / status chip | `Notification.BigTextStyle`, next departure countdown, following departures as text | Eligible to request Live Update promotion; Samsung chooses the surfaces and appearance |
| Expanded lock-screen Now Bar on Samsung API 37 | `RemoteViews` in `android.ongoingActivityNoti.nowbarExpandRemoteView` only | Experimental OEM extension, verified on the owner's firmware with its existing developer override |

Live Updates allow standard style, `BigTextStyle`, `CallStyle`, `ProgressStyle`, and `MetricStyle`. Eligibility requires an ongoing notification, title, promotion request, and a channel above `IMPORTANCE_MIN`. Ordinary custom notification views, group summaries, and `setColorized(true)` are excluded. The renderer leaves `contentView`, `bigContentView`, and `headsUpContentView` null. The Samsung view lives in an extra and does not alter the Android template. This preserves framework eligibility; it does not make the OEM extension a supported Android API. [Live Update requirements](https://developer.android.com/develop/ui/views/notifications/live-update), [AOSP custom-view eligibility check](https://github.com/aosp-mirror/platform_frameworks_base/blob/android16-release/core/java/android/app/Notification.java).

## API and version matrix

| API | Introduced | Relevance |
| --- | --- | --- |
| `Notification.ProgressStyle` | Android 16 / API 36 | Journey progress with points, segments, and a tracker; optional here |
| `Notification.Builder.setShortCriticalText(String)` | API 36 | Compact status-chip text |
| `Notification.hasPromotableCharacteristics()`; `FLAG_PROMOTED_ONGOING` | API 36 | Check formatting eligibility; inspect actual system promotion |
| `NotificationManager.canPostPromotedNotifications()` | API 36 | Check whether the app is allowed promotion |
| `Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS` | API 36 | Open promotion settings |
| Framework `setRequestPromotedOngoing(boolean)`; `EXTRA_REQUEST_PROMOTED_ONGOING` | **36.1** | Request promotion |
| `Manifest.permission.POST_PROMOTED_NOTIFICATIONS` | **36.1** | Manifest permission, `normal\|appops`, additional to `POST_NOTIFICATIONS` |
| `NotificationCompat.Builder.setRequestPromotedOngoing`; `setShortCriticalText` | AndroidX Core 1.17.0 | Compat alternatives; the SDK 37 app uses framework methods |
| `Notification.MetricStyle` | Android 17 / API 37 | Up to three changing metrics; `setCriticalMetric(int)` selects a chip candidate |

Sources: [ProgressStyle](https://developer.android.com/reference/android/app/Notification.ProgressStyle), [framework Builder](https://developer.android.com/reference/android/app/Notification.Builder), [Notification](https://developer.android.com/reference/android/app/Notification), [NotificationManager](https://developer.android.com/reference/android/app/NotificationManager), [Settings](https://developer.android.com/reference/android/provider/Settings), [permission](https://developer.android.com/reference/android/Manifest.permission#POST_PROMOTED_NOTIFICATIONS), [Compat Builder](https://developer.android.com/reference/androidx/core/app/NotificationCompat.Builder), [MetricStyle](https://developer.android.com/reference/android/app/Notification.MetricStyle).

The 36 versus 36.1 distinction matters if supporting older devices later. A plain API 36 version check does not establish availability of the 36.1 framework methods. Android 16 documents `SDK_INT_FULL` and `VERSION_CODES_FULL` for minor-version checks. [Major and minor API releases](https://developer.android.com/about/versions/16/features).

## Countdown, permission, and user control

Android supports a system countdown with `setWhen`, `setUsesChronometer(true)` and `setChronometerCountDown(true)`. The locked native work title reads `Partir dans X min`, with train time, platform and available status in its subtitle; the unlocked title is only `X min`. The unlocked chip keeps `setShortCriticalText` for rounded-up leave-by minutes and uses a walking icon; the locked work capsule omits critical text to expose the train subtitle. Ordinary unlocked titles retain `Dans X min`. Native header chronometers are disabled. The custom expanded lock-screen card uses a system chronometer for the leading leave-by time beside its train time; following rows show left-aligned `Train de HH:mm · Partir dans X min`, without seconds or platform. AOD uses minute text instead. The shared projection updates minute boundaries without another network fetch. [Builder reference](https://developer.android.com/reference/android/app/Notification.Builder), [RemoteViews reference](https://developer.android.com/reference/android/widget/RemoteViews).

`POST_NOTIFICATIONS` remains the normal runtime notification grant. Promotion has a separate manifest permission and user control. `hasPromotableCharacteristics()` ignores user preferences and does not guarantee promotion; `FLAG_PROMOTED_ONGOING` is set by the system and cannot be forced by the app. [Permission reference](https://developer.android.com/reference/android/Manifest.permission#POST_PROMOTED_NOTIFICATIONS), [Notification reference](https://developer.android.com/reference/android/app/Notification).

Use **`Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS`** with **`Settings.EXTRA_APP_PACKAGE`**, falling back to app notification settings if no activity handles it. The Live Update guide mentions `ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS`, but that name is absent from the current `Settings` reference. The implementation follows the API reference and `NotificationManager` documentation. [Settings action](https://developer.android.com/reference/android/provider/Settings#ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS), [promotion check](https://developer.android.com/reference/android/app/NotificationManager#canPostPromotedNotifications()).

Live Updates should represent user-initiated, ongoing, time-sensitive activity with a distinct start and end. Ambient upcoming events do not qualify. Explicit background monitoring is supported with an Unpin action. The app's toggle starts monitoring; Stop, dismissal, or reboot ends it. `setDeleteIntent` handles dismissal. This user-started design supports eligibility but does not establish that an arbitrarily long session will qualify. [Usage and dismissal criteria](https://developer.android.com/develop/ui/views/notifications/live-update).

## Background execution and freshness

The implementation declares `specialUse`, `FOREGROUND_SERVICE_SPECIAL_USE`, and `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE` for user-started departure monitoring. This type covers valid foreground use cases not covered elsewhere; Google Play reviews the declared explanation. It is an implementation choice, not proof of Play acceptance or an exemption from power management. A Play release needs the required FGS declaration and demonstration. [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use), [Play requirements](https://support.google.com/googleplay/android-developer/answer/13392821).

`dataSync` covers fetching/transferring data, but for apps targeting Android 15+ its background services share a six-hour allowance per 24 hours. `Service.onTimeout(int, int)` requires stopping promptly; creating another service does not bypass the allowance. Relabeling ordinary data fetches as `specialUse` does not establish a valid use case. [Service types](https://developer.android.com/develop/background-work/services/fgs/service-types#data-sync), [timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout).

Start monitoring from visible app interaction. Android 12+ restricts background FGS starts, with specific exemptions such as notification interaction. Periodic WorkManager work has a **15-minute minimum**, inexact execution, and constraint-related delays; it cannot implement minute-by-minute departure polling. Long-running workers use an FGS and can consume job quotas on Android 16+. [Start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), [periodic work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work), [long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running).

Doze can suspend network access, defer jobs, and ignore wake locks. A foreground service affects App Standby classification but is not a blanket promise of uninterrupted network refresh during deep idle. The app shares a 60-second fetch cooldown with the board and only displays a live countdown for fresh predicted data after a successful fetch. Offline/stale data retains absolute times; there is no guarantee of precise polling while the phone sleeps. [Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby).

## Samsung device acceptance

Record the Galaxy model, Android/One UI versions, notification permissions, and battery settings. Emulator checks do not prove Samsung promotion. Run with ordinary user settings; a developer-option override is diagnostic, not evidence of default availability.

1. Enable the app's departure-monitoring toggle and grant notifications. Confirm the next usable departure, positive countdown, and up to three following services refer to the saved journey.
2. Check the notification shade, lock screen, AOD, and status bar. Open the app's promotion settings; also check Samsung **Settings > Lock screen and AOD > Now Bar** and the app's available live-notification controls. Record which surfaces actually appear. Missing promotion must leave a usable standard notification.
3. Expand/view details, tap to open the board, and use Stop. Start again and dismiss where allowed. Confirm each stop/dismissal removes the notification and ends monitoring without immediately reposting.
4. On the tested Samsung firmware, tap the lock-screen capsule to expand the custom card. Check padding, readable colors, next departure, countdown, following departures, and Stop. Confirm the collapsed capsule has one set of text and the notification center still has its native card and Stop. Check light/dark theme, large text, and TalkBack.
5. Background the app, remove its task, lock the screen, and leave the unplugged device idle. Compare refreshing before and during Doze; use the official `adb shell dumpsys deviceidle force-idle` / `unforce` procedure when available. Verify delayed fetches do not leave stale live estimates, and refresh resumes after waking.
6. Test network loss/recovery, stale/theoretical predictions, all-cancelled/empty results, a saved-journey change, notification permission/channel revocation, and reboot. Check countdown suppression, appropriate messages, journey consistency, immediate settings changes, and monitoring remaining off after reboot.

These steps cover broader acceptance; the focused physical-device findings below do not establish all of them.

## Physical Samsung findings, 2026-11-21

Tested SM-S948B, Android 17/API 37, One UI version property `90000`. With ordinary settings, the app had notification and promotion permissions and the posted notification had `FLAG_PROMOTED_ONGOING`, but Samsung's OngoingActivityController **Showing list** did not contain it. The lock screen displayed a regular notification only.

The connected device's own SystemUI implementation supplies the decisive primary evidence: `NotificationEntry.setSbn` filters RON (eligible Android ongoing notifications) through `AllowedOngoingActivityListManager` before assigning `mIsRon`. Its developer test setting, `Settings.Secure.enable_notification_nowbar_test`, permits testing this path. No Samsung system code or APK is included in this repository.

Changing only that developer setting from absent to `1` and reposting the same fresh synthetic notification changed Showing-list membership from false to true. Actual lock-screen Now Bar and expanded Samsung notification rendering were visually verified. This is a **development-device override**, not a production app integration API or proof that ordinary Samsung devices will accept the app. No automation-identity extras, allowlist spoofing, privileged permissions or reflection were added to the app.

The metric template was also evaluated on this device: Samsung displayed its metrics but omitted the content text containing following departures. The final renderer keeps native BigTextStyle, a countdown title, a compact critical countdown, a bold departure/platform/status line, the route and three following times. Samsung owns card geometry and action spacing.

Read-only repro (no captures or notification text are saved):

```powershell
python scripts/check_samsung_live_update.py SERIAL
```

For a deterministic synthetic probe, install the debug app and test APKs with `adb -s SERIAL install -r` (preserves app data), then run only `NotificationInstrumentationTest#samsungLiveUpdateHardwareProbe` with instrumentation arguments `samsungProbe=true` and `holdMs=55000`. During the probe, pass `9199` as the script's second argument. It labels the route as a test and removes that notification in `finally`; it does not edit journey or notification preferences. Instrumentation stops the normal app process, so reopen the normal app afterwards to resume an enabled monitor. Do not run the whole connected-device suite on a personal phone: other tests exercise saved settings.

All phone captures must stay outside the repository. Use an explicit temporary directory: this environment's default `TEMP` can resolve to the workspace. Preserve and restore the original developer setting unless the phone owner explicitly requests otherwise.

## Hybrid Now Bar follow-up

The final implementation keeps the expanded lock-screen card custom and the notification center native. The two Samsung expanded-view fields have different contracts on the tested SM-S948B / API 37 / One UI `90000`:

- `android.ongoingActivityNoti.expandedRemoteView` controls Samsung's custom notification-center card. The phone's `services.jar`, `NotificationManagerService.fixNotification`, explicitly removes it when the package is outside `mRonRemoteViewAllowList`. The policy is managed through Samsung's `usingRonRemoteViewAllowList` / `ronRemoteViewAllowList` settings. The developer Now Bar test switch is not consulted by this guard.
- `android.ongoingActivityNoti.nowbarExpandRemoteView` controls the expanded lock-screen Now Bar independently. `OngoingActivityData` reads it for native promoted notifications, and `OngoingActivityDataHelper.convertOngoingActivityData` forwards it to `NowBarItem.setOngoingExpandView`. The phone retains and renders it without the custom-shade allowlist.

The renderer therefore attaches **only the second field**, on Samsung API 37 throughout the user-started monitoring session. It does not set Samsung's `style`, `expandedRemoteView`, or `nowbarRemoteView`. Omitting `style` keeps Samsung's native RON path and the standard `BigTextStyle` shade, including following times and Stop. Omitting `nowbarRemoteView` avoids drawing a custom fragment over the native capsule's title/countdown. All ordinary Android custom-view fields stay null.

The expanded lock-screen card uses Samsung's default host background and corner clipping, with transparent app content, 16dp horizontal and 12dp vertical insets, native system type, a line badge, departure/countdown, platform/status and three following rows. It supplies no root drawable, tint or corner outline: a second rounded surface would visibly overlap the system material. Content previews simulate a dark host; only device captures verify the actual Samsung background. The Stop action sits beside the following departures instead of reserving a separate row, retaining a 48dp target. AOD retains the complete timetable on Samsung's ambient surface with muted monochrome text, no filled line badge or action, and a minute-resolution countdown instead of a ticking chronometer. The service initializes this presentation from `PowerManager.isInteractive` and rebuilds it on screen-on/off events, independently of app light/dark theme.

The unlocked native pill/title shows fresh minutes remaining; the locked capsule keeps its line/destination title and native critical countdown to avoid repeating the countdown twice. The service includes keyguard state in its rendering cache and listens for unlock, so the title switches without waiting for a network refresh. On the connected Samsung, the unlocked chip was captured as `7 min`, and tapping it opened the native card headed `Dans 7 min`. The compact translucent expanded card was inspected against the real wallpaper. Light/default and dark/1.3-font-scale renderer/regression runs pass, along with debug builds, JVM tests and lint. Normal monitoring was restored and the journey/session preference bytes match the pre-test snapshot.

Promotion follows the active monitoring session, not prediction freshness. Loading, stale, theoretical, empty and failed responses retain the promotion request and Samsung expanded view. Unreliable countdowns and timing statuses disappear; stale/failed responses carry a warning. Fresh responses restore timing automatically on the same notification ID. Disabling, Stop, dismissal and permission revocation still end monitoring. Preference writes are serialized; a pending enable cannot restart the service after Stop, and the service does not write a duplicate Stop when observing a disabled setting. There is one monitoring switch; legacy `notification_style` values are ignored without clearing the saved journey or boot-bound session.

Actual phone captures verified the clean collapsed capsule, custom expanded lock-screen card, and native notification center. Samsung SystemUI reports native style `0` and `custom: false`; that latter diagnostic refers to its custom **shade** card, not whether the separate expanded Now Bar view exists. Screenshots and extracted firmware stay outside tracked repository paths; the repository contains no Samsung binary or personal phone capture.

The phone's previously enabled `enable_notification_nowbar_test=1` remains unchanged. This is experimental compatibility with this firmware, not proof of ordinary production promotion or future One UI support. See [Android's public Live Update requirements](https://developer.android.com/develop/ui/views/notifications/live-update) for the supported base notification contract and [Samsung's Now Bar guide](https://www.samsung.com/us/support/answer/ANS10004605/) for user-facing controls.

## Refinement and session recovery verification, 2026-11-21

Before the fix, the read-only device check twice found notification 1001 still posted by a running foreground service, but with `requestPromotedOngoing=false`, no promoted flag and no Samsung Showing-list entry. It later recovered in the same process. The previous implementation explicitly withdrew promotion and removed the expanded view whenever the next prediction became stale. A new instrumentation assertion was run against that implementation and failed on this exact promotion request.

The final debug app/test builds, 17 JVM tests and lint pass (no lint errors; existing warnings remain). The notification/settings regression run reports 12 tests: 11 pass and the opt-in Samsung probe is skipped there. It covers stale/failure recovery and repeated toggles in one process, Stop during an in-flight enable, service-start failure rollback/retry, lifecycle continuity, permissions and renderer behavior. Light/default and dark/1.3-scale notification previews were inspected, including long routes, unavailable data and the full ambient timetable.

The opt-in Samsung probe passes separately on SM-S948B / API 37 / One UI `90000`, retaining actual promotion through fresh, stale, failed, empty and fresh-again updates to the same notification ID. A three-minute probe supplied the awake, expanded-AOD and restored-awake captures. The real monitoring service was then resumed: its actual stale feed retained the expanded card and refresh warning in Samsung's Showing list, switched to black/monochrome on AOD, and restored the awake styling on wake. Samsung normally hides its ongoing card while the app itself is foreground; the read-only check should run after backgrounding the app.

Phone preference bytes were compared before/after and match exactly. The developer switch remains `1`; synthetic notification 9199 is removed, and normal monitoring remains active. Captures, preference snapshots, firmware extracts and raw logs stay in ignored local caches, outside tracked files. Prolonged idle and TalkBack were not tested. The independently reported indefinitely stuck state was not reproduced on the original build; the captured withdrawal and deterministic same-process stop/start failure paths are covered by the regression checks above.

A follow-up device check confirmed that Samsung already supplies the expanded card's translucent background and rounded clipping. Removing the app's drawable and root tint eliminates the mismatched inner corners. Awake, AOD and restored-awake captures retain all timetable rows; the opt-in promotion probe and transparent-root renderer regression pass.

## Leave-by presentation follow-up

Verified on the owner's Samsung phone on 2026-11-23 with an isolated synthetic notification: the status-bar pill uses the walking icon and leave-by minutes; the expanded lock-screen card pairs each actual train time with a ticking leave-by timer; AOD retains the timetable and minute countdowns. The native title no longer repeats its timer. Phone screens were inspected in memory only; no phone screenshots were saved. The test notification is removed on completion and does not change the saved journey, routine or notification preference.

### Mixed freshness and stable leave-by layout

A real-session follow-up reproduced the case where the first train's record was older than the following trains. Suppressing only that countdown removed the pill's critical text and left the lock-screen card led by a train clock. Leave-by mode now keeps a planning countdown from each known, non-cancelled time, with a refresh warning when needed and the consistent `Partir dans` caption. The lock screen leads with a large leave timer paired with `Train de HH:mm`; the locked capsule carries minutes in its title and train details in its subtitle. Ordinary train-departure mode retains its stricter freshness rules. Tests reapply fresh, old, failed, empty and ordinary-mode presentations to the same RemoteViews in awake and ambient variants. Verified on the phone's existing automatic session after update; its session ID and AtWork phase were preserved. No phone screenshots were saved.

Latest work-mode presentation: the collapsed capsule reads `Partir dans X min` above train time, platform and available status. Expanded content keeps `Partir dans` above the leading ticking timer beside `Train de HH:mm`; subsequent rows pair train times with left-aligned `Partir dans X min`, accenting only the countdown phrase when awake and staying monochrome on AOD. Ordinary mode retains its presentation, including countdown minutes in the unlocked chip. The actual work capsule and expanded card were inspected in memory on the phone after updating, preserving its active session; no phone screenshots were saved.

Work-mode native titles depend on keyguard state: locked uses `Partir dans X min` with train details underneath; unlocked uses only `X min` so Samsung’s status chip cannot truncate the action wording and hide the time. Keep critical minutes on the unlocked notification, omit them on the locked work capsule, and rebuild on unlock/lock transitions. The expanded card retains its explicit `Partir dans` caption in both states.

Repeated-unlock regression: `RECEIVER_NOT_EXPORTED` allowed screen events but dropped `USER_PRESENT` from SystemUI, leaving the locked title until the next timetable update. The service registers its protected-system-broadcast filter with `RECEIVER_EXPORTED`. A background-service instrumentation test drives five real sleep/wake/unlock cycles and requires the posted title to follow each state within two seconds. This avoids polling or extra network requests. See [Android broadcast receiver guidance](https://developer.android.com/develop/background-work/background-tasks/broadcasts).

Unlocked chip contract applies to both work and ordinary monitoring: the native title and critical text show only `X min`. If there is no known upcoming train, the title is an em dash rather than route/action text. Ordinary mode computes chip minutes from the latest known departure even when live timing expires, retaining the existing warning and strict freshness rules for the expanded live countdown. Locked ordinary presentation is unchanged.
