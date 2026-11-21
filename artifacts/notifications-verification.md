# Departure notification verification

Date: 2026-11-21.

## Automated checks

- Debug app and instrumentation APK assembly passed.
- 16 JVM unit tests passed, including shared request throttling, failed-request cooldown, obsolete journey responses, countdown freshness, rollover, cancellation and boot-bound session state.
- Final combined assembly/unit/lint/emulator command passed: 16 JVM tests and 33 API 37 emulator tests, with zero failures or skips. See notifications-final-checks.log and the Gradle test reports.
- After the line-marker contrast refinement: all seven notification/settings instrumentation checks passed in light/default text and dark/1.3 text configurations.
- Notification instrumentation verifies framework promotion eligibility, native critical-countdown text, custom RemoteViews chronometers, accessible line colors, DataStore reopening, service continuity after the activity closes, style replacement without duplicate fetches, Stop/dismissal and the denied-permission boundary.
- Lint passed. Existing dependency-update, unused starter-resource and redundant activity-label warnings remain; no new notification warnings.
- Tests use synthetic departures through FixtureTestRunner; no PRIM requests are made by activity/service tests.

## Visual evidence

Target: Pixel 10 Pro emulator, Android 17/API 37, 1280 × 2856. This is not Samsung firmware.

Final captures are under .impeccable/review/notifications/light/ and dark-large/: native-template, custom-compact-template, custom-expanded-template, custom-long-template, custom-stale-template and notification-settings. They show real framework RemoteViews inflated on the emulator and the Compose settings screen. The extra light/notification-native-chip.png shows an actual SystemUI status-bar countdown.

SystemUI shade automation produced unreliable launcher/transparent captures, so those invalid files were removed. The template previews establish text/layout rendering, not actual promoted card or Samsung capsule geometry. Theme and font scale were restored to their original values (night mode off, scale 1.0).

The native promoted card has a system-imposed text budget, so the three following times share a compact line. Custom expanded content preserves the detailed rows. The custom renderer uses a system chronometer; the final native renderer updates critical minutes remaining at minute boundaries.

The notification/settings extension preserves the incumbent Material typography and forest/lime visual system. DESIGN.md remains unchanged; SETTINGS.design.md and NOTIFICATIONS.design.md describe the extension.

Independent finish review: **ship** at the framework template/settings scope, with no material fixes. The review does not claim Samsung promotion or final capsule/shade geometry.

## Samsung hardware follow-up

Physical SM-S948B, Android 17/API 37, One UI property `90000`, tested over ADB on 2026-11-21. No phone screenshots are retained in the repository; captures used explicit storage under the owner's AppData/Local/Temp.

- Reproduced the reported symptom: notification and promotion permissions granted, Android `PROMOTED_ONGOING` flag present, but no Samsung Showing-list membership or lock-screen Now Bar.
- Inspected the connected device's SystemUI implementation and identified its additional app-allowlist gate. Changing only `enable_notification_nowbar_test` from absent to `1` made the same eligible synthetic notification appear in Samsung's Showing list and lock-screen Now Bar. The read-only `scripts/check_samsung_live_update.py SERIAL 9199` returned exit 1 before and exit 0 after that change. This demonstrates developer-mode operation, not ordinary production eligibility.
- The final native layout uses line/destination, compact countdown, bold departure/platform/status, the wrapping route and all three following times. It avoids the crowded Samsung header chronometer. MetricStyle was evaluated but omitted following-departure text on this phone and was not retained.
- The focused hardware probe passed against the installed debug APK, using a separate test-labelled notification ID and removing it afterwards. Saved journey and notification preferences were preserved. The normal app was reopened and its foreground monitor was confirmed active afterwards.
- A fresh hardware visual review returned **fix** for a duplicated lock-screen countdown. Its corrected destination/countdown lines were recaptured with a long route; the reviewer scored the fix **resolved**, disposition **ship**, only for the lock-screen capsule and expanded notification.
- Final unit suite: **17 tests, zero failures/errors/skips**. Assembly and lint passed; see notifications-samsung-build.log. Minute-boundary projection updates and stale-countdown suppression have regression coverage.
- Final complete API 37 emulator instrumentation invocation returned `OK (34 tests)` in 138.873 seconds; the hardware-only probe is opt-in and skipped in that invocation. See notifications-samsung-regression.log. The probe passed separately on the Samsung.
- The Samsung developer switch was originally absent and was restored to absent after testing. The normal installed app's monitoring notification remains active; the synthetic probe notification was confirmed removed. Keeping the broader developer test override enabled requires the owner's pending choice. Top-chip visual verification still needs an unlocked phone.

### Normal-session follow-up

After the owner reported that both surfaces were still absent, the developer switch was enabled and the normal monitoring toggle was restarted through the app. The read-only check then confirmed notification ID 1001 was Android-promoted and present in Samsung's Showing list. An actual unlocked home-screen capture showed the train status chip counting from 12 to 11 minutes for the live departure, with no fixture or instrumentation running. The normal session was also checked on the settled lock screen (`showing=true`, `occluded=false`). Captures remain only in explicit temporary storage. The Samsung developer switch is now left enabled for this development app; it also permits other eligible apps to test Now Bar display.

## Remaining hardware acceptance

- Ordinary Samsung promotion without the developer override, plus AOD rendering. Lock-screen Now Bar, the top status-bar chip and expanded rendering are verified under the override.
- TalkBack and long idle/Doze behavior on that device.
- Google Play review of the specialUse foreground-service declaration before distribution.

See ../docs/notifications.md for primary sources and the Samsung acceptance procedure.
