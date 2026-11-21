# Saved journey settings verification

2026-11-18. Native Android, emulator-5554 (API 37). No physical-device or tablet checks.

- Debug app and instrumentation APK builds passed.
- JVM tests passed: 9 total, including 8 new settings/departure-state tests.
- Android lint passed with existing dependency/manifest warnings and no errors.
- Full instrumentation suite passed: 24 tests, including 7 new settings tests. This run used the project's existing debug signing key and preserved the installed emulator application's data.
- After the review fix, the settings instrumentation suite passed again: 8 tests, including the added legacy-identity regression. The fix maps the original SIRI stop/terminus to verified catalogue IDs for selected-radio feedback without changing the draft or enabling Save.
- The final focused rendering test passed with an explicit accessibility assertion for the selected station. Live accessibility checks also confirmed the current stop and direction are selected while Save remains disabled.
- Two focused instrumentation tests passed again at 360dp width and 1.3x text, including UI saved-state restoration during search and the complete search/select/save/return flow.
- Original emulator settings were restored: density 480 (no override), font scale 1.0, night mode off.
- Synthetic persistence checks reopen a temporary DataStore and never modify the real saved journey. Test catalogue and departure fixtures do not consume PRIM quota.

## Live integration checks

Three authenticated, read-only PRIM requests verified the actual catalogue schemas: 2,026 lines (paginated), 58 stop areas for J, and 8 J route records with duplicate main termini. Credentials were read in-process and never printed.

The real APK's direction picker displayed Ermont–Eaubonne, Gare Saint-Lazare, Mantes-la-Jolie and Pontoise. Live line search distinguished a replacement Bus J from Train Transilien J and remained usable above the keyboard.

One public IDFM `relations` lookup returned 10 records mapping the legacy Ermont terminus ZdA `47898` to catalogue ZdC `65669`, confirming the identifier bridge. Live coverage still depends on the provider; arrival-only records remain excluded.

## Visual evidence

Captures in `.impeccable/review/` include light/dark settings, line selection, empty/error states, real catalogue direction search, keyboard-visible search, and compact phone layouts at 1.3x text. Fixture captures contain synthetic data; files ending in `live` show the actual APK and PRIM catalogue. The native platform skips the web HTML/CSS detector.

The existing DESIGN.md and theme tokens were retained. SETTINGS.design.md records the new surface; README.md and PRODUCT.md describe the configured journey behavior.

Independent finish review marked the selection-feedback fix resolved and ready to ship after checking the refreshed live stop and direction captures. That final verdict is scoped to the identified fix.

## 2026-11-21 refinements

- Added transport-type navigation before line search, with lines restricted to the chosen type and Back returning to the type list.
- Saving a different journey now fetches immediately and starts a new 60-second cooldown. Regression checks cover the boundary at 59/60 seconds and obsolete responses after switching back to an earlier journey.
- The board omits the station's trailing city qualifier and provider/time-zone footer copy. Refresh is absent while busy or cooling down.
- Debug builds, lint and all 10 JVM tests passed. The full emulator instrumentation suite passed: 26 tests. A focused rendering check also passed at 360dp width and 1.3x text, capturing both themes. Emulator size and font scale were restored afterward.
- Installed with the existing user's default debug signing key, preserving app data. No physical-device checks were performed.
- Fresh native fixture captures in `.impeccable/review/` cover transport types, compact large text, line choices and loading/ready boards. Independent finish review returned `disposition: ship` for this refinement, with no material fixes.
- Final live smoke check confirmed Bus, Tramway, Métro, Transilien and RER categories plus the remaining catalogue types. The provider's `Train Transilien` label is normalized to `Transilien`, covered by a JVM assertion. Selecting it showed only Transilien lines; Back returned to transport types. No journey was saved during this smoke check. Build, lint and JVM tests passed again after that label mapping.
