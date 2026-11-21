# Samsung notification merge verification

Verified on 2026-11-21. The accepted result is one monitoring mode: a native collapsed Now Bar capsule, the custom expanded lock-screen departure card, and a native notification-center card.

## Implementation

The notification uses Android BigTextStyle and requests promoted ongoing presentation when a fresh countdown exists. Ordinary contentView, bigContentView and headsUpContentView remain null. On Samsung API 37 only, the fresh notification also carries `android.ongoingActivityNoti.nowbarExpandRemoteView`. It does not supply Samsung's custom shade, compact-view or style extras. Stale data stays native without the private expanded-view extra or live countdown.

The expanded card retains the forest/lime departure hierarchy, theme-aware opaque background, padded route and following departures, and an explicit Stop action. The old style selector and compact custom layout are removed. Legacy style preferences are ignored; saved journeys and monitoring preferences are retained.

## Automated checks

| Check | Result | Evidence |
| --- | --- | --- |
| Debug app and instrumentation APK builds, JVM tests, lint | Pass; 17 JVM tests, no lint errors | notifications-samsung-merge-checks.log |
| Full API 37 emulator suite | 35 tests passed | notifications-samsung-merge-emulator.log |
| Final notification, settings and preview tests, light/default text | 9 tests passed | notifications-samsung-merge-light.log |
| Final notification, settings and preview tests, dark/1.3 font scale | 9 tests passed | notifications-samsung-merge-dark-large.log |
| Opt-in physical Samsung promotion probe | 1 test passed | notifications-samsung-merge-hardware.log |

The final targeted runs followed the final text/resource corrections. The dark emulator was restarted and its keyguard dismissed after an infrastructure failure before the successful run. Tests cover native eligibility, expanded RemoteViews content and click wiring, stale fallback, legacy preferences, monitoring lifecycle, and settings behavior. Lint retains existing dependency/resource warnings. `git diff --check` passes.

## Physical Samsung verification

Device: SM-S948B, Android 17/API 37, One UI property 90000. The existing `enable_notification_nowbar_test=1` setting was left unchanged. The final APK was installed using the existing debug signing key without uninstalling the app.

Actual captures outside the repository:

- `C:/Users/Julien/AppData/Local/Temp/tothehome-samsung-merge/hybrid-collapsed.png`: clean native capsule with a single title/countdown; no doubled text.
- `C:/Users/Julien/AppData/Local/Temp/tothehome-samsung-merge/hybrid-expanded.png`: full custom card with route, departure, ticking countdown, platform/status, three following departures and Stop.
- `C:/Users/Julien/AppData/Local/Temp/tothehome-samsung-merge/hybrid-shade.png`: native notification-center card with departure details and Stop.

These use explicitly identified synthetic test content. The probe cancels notification 9199 in finally; the final notification-manager check confirms no active app notification remains (9199 appears only in the system archive). Saved monitoring was off and remains off; the saved journey/settings were preserved.

Emulator previews are under `.build-cache/tmp/notifications-hybrid-review/{light,dark-large}`. They verify native and custom template layouts, long routes, stale data and settings; they do not establish Samsung rendering.

## Finish review and limits

The independent visual finish review returned **ship**, with no material fixes, after inspecting all 11 required current phone/emulator captures. The historical user-uploaded baseline JPGs were unavailable on disk; the current captures were available and reviewed. The review confirmed the clean capsule, custom expanded hierarchy, native shade, long-route adaptation and readable settings.

The Samsung expanded-view field is undocumented and deliberately limited to the tested API level. Firmware changes may require adjustment. Physical verification used the phone's existing developer override and does not establish promotion eligibility on an unmodified production device. TalkBack and prolonged idle behavior were not checked. Stop/open click wiring was tested on the emulator; the personal phone's live monitoring was not enabled or stopped for this check.
