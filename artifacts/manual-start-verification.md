# Manual work-departure start

Verified on 2026-11-23 using Android API 37 emulator-5554.

- Settings adds **Démarrer maintenant** under the enabled work routine, using the existing green Material palette, spacing and full-width button pattern.
- The manual action shares the scheduled checkpoint and automatic service. It bypasses weekday, check time and the daily handled marker, while retaining routine enablement, permissions, active-session exclusion, work-area confirmation and normal exit/return/expiry behavior.
- Checking displays a spinner and disables repeat starts. Active automatic or manual monitoring prevents restart. Failed manual starts show a toast once per attempt, with an available retry; no helper/result paragraph remains under the button. The Notifications section describes checking without claiming presence has already been confirmed.
- Debug app and instrumentation APK builds, lint and all 24 JVM tests pass.
- All 16 focused WorkRoutineSettingsTest and WorkRoutineInstrumentationTest tests pass. New tests cover schedule bypass, active/disabled exclusion, outside-zone rejection, retry inside the zone, duplicate starts and UI states. Existing exit, return, expiry, persistence and stop-race tests also pass.
- The first emulator run encountered a pre-existing UID-level exact-alarm denial overriding the package-level allowance. The instrumentation access helper now grants both levels; the focused rerun passes. The original emulator UID-level denial was restored after verification.
- Native fixture captures under `.impeccable/review/work-routine/manual-start-*.png` cover the full Settings hub and ready, checking, active and outside states. Dark captures use 1.3 text scale. Fixture locations are synthetic; departure tests use the offline fixture repository.
- Independent finish review returned **ship**, with no material findings in the requested scope. Existing DESIGN.md was preserved; the addition follows its established settings composition and theme tokens. No web detector ran for native Compose UI.

The initial UI verification did not include a physical device, tablet or real-world GPS, and did not modify the personal phone. A later Samsung acquisition fix and hardware validation are recorded in `samsung-location-verification.md`.

Follow-up: removed the helper/result paragraph and wired manual failures to a native long toast. Build and lint pass; all 7 settings UI tests pass again, including once-per-attempt failure callbacks, retries, exception feedback and no replay of historical/successful outcomes. The large-text Notifications assertion now scrolls directly to its target. Light and dark fixture captures were refreshed.
