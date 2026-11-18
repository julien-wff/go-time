# Verification

- Debug APK built and installed on the Android 37 emulator.
- Real PRIM departures loaded successfully using the local credential.
- 12 instrumentation tests passed (11 new parser/UI tests and the existing application-context test).
- JVM unit test task passed.
- Android lint passed; remaining reports are dependency-update suggestions and starter-resource notices, with no errors.
- Inspected the live light theme and a 360dp dark phone at 1.3x text. Content scrolls, long uncertainty labels wrap, and the date moves beneath its heading.
- Independent finish review: **ship**, no material fixes requested.
- Emulator display size, font scale and light theme restored after verification. App left installed and open.

Evidence: `departures-live.png`, `departures-dark-large-text.png`, `departures-dark-footer.png`, `instrumentation-tests.log`, `build-checks.log`.

Limits: private development build; the compiled API credential is extractable from the APK. Android SDK 37 minimum inherited from the starter. No physical device or tablet was tested.

## Critique fixes — 18 November 2026

- Departure countdowns now require fresh predicted data and no refresh error. Stale and failed boards keep absolute times without estimate text; theoretical services have no live countdown.
- Remaining services use "Autres départs" so earlier cancellations are not described as following trains.
- Header gaps reduced by 34dp in total, preserving the existing typography and visual identity.
- Offline debug app/test builds, JVM tests and Android lint passed. Lint retains existing warnings, with no errors.
- All 16 instrumentation tests passed on emulator-5554, including prediction expiry/recovery, stale imminent departures, theoretical times, failed refreshes and cancellation grouping.
- Visually inspected the installed app in light theme and dark theme at 360dp with 1.3× text. No clipping in the checked views; the compact header and reduced stale-row metadata expose more departures.
- Emulator size, font scale and light theme restored; device screenshot temporary file removed.

Evidence: `critique-fixes-checks.log`, `critique-fixes-instrumentation.log`, `critique-fixes-light.png`, `critique-fixes-dark-large-text.png`.

Limits: no physical-device, tablet or TalkBack checks in this pass. Live feed freshness still depends on the existing 180-second source threshold; screenshots show feed observations, not timetable guarantees.

## Follow-up spacing and next-train supporting text

- Added 8dp above and 8dp below the J/direction block (16dp and 24dp gaps respectively).
- When the live countdown is unavailable, the hero shows the supplied scheduled time as "Prévu à HH:mm", falling back to "Horaire communiqué" when no schedule exists. Stale predictions still do not show a live countdown or estimate claim.
- Debug builds, JVM tests and lint passed; both modified stale/error UI tests passed on emulator-5554.
- Inspected the current stale-feed fallback in light theme and dark theme at 360dp with 1.3× text. Emulator settings restored and device temporary screenshot removed.

Evidence: `critique-followup-checks.log`, `critique-followup-instrumentation.log`, `critique-followup-before.png`, `critique-followup-light.png`, `critique-followup-dark-large-text.png`. No physical-device or TalkBack checks in this follow-up.

## Next-train card polish

- Grouped the departure time and platform in a wrapping row. Countdown and fresh status share an optional supporting row; absent details reserve no space.
- Scheduled time appears once only when it differs from the displayed departure clock time. Removed generic fallback/estimate copy, the placeholder mission and the extra train number from this card.
- Debug app/test builds, JVM tests and Android lint passed. Existing lint warnings remain.
- Full instrumentation suite passed: 17 tests (`card-polish-instrumentation.log`).
- State regression checks passed on emulator-5554 in light mode and at 360dp width with dark mode and 1.3x text. Covered on-time, stale, missing metadata, delayed, at-platform and theoretical services. Screenshot fixtures are synthetic test data.
- Visually inspected the populated, sparse, missing-platform and delayed layouts. Text wraps without clipping; stale data keeps absolute time and platform without a blank status area. Emulator settings restored.

Evidence: `card-polish-checks.log`, `card-polish-states.log`, `card-polish-dark-states.log`, and `card-polish-{on-time,stale,missing,delayed}.png` with matching `card-polish-dark-*.png` captures. No physical-device, tablet or TalkBack checks in this pass.
