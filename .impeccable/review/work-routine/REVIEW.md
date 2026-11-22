# Work routine review

Reviewed on the Android API 37 emulator, 2026-11-22.

- Settings separate the saved journey, weekday work routine and notification controls. Journey edits keep explicit Save; confirmed routine edits save immediately.
- Light and dark settings remain readable at 1.3× font scale; the notification controls remain reachable by scrolling. Main-board settings icon is vertically centered with the station heading.
- The settings refinement uses a shared row rhythm and dividers between sections. Explanatory paragraphs are removed; the next verification remains. Work coordinates resolve to a street number, street and city through the native asynchronous geocoder; coordinates remain a fallback when offline. Address results are reused in memory.
- The radius slider offers 25, 50, 75, 100, 150, 200 and 500 m. Existing saved intermediate radii remain readable until a new selection is confirmed.
- Missing permissions use tonal action panels. The background-location request opens the system's Location permission page directly, including on a repeat attempt after backing out. The test matches the exact system option and captures the native page.
- Native Google Maps tiles and native Places search were exercised with a public Paris station, using the configured Android key. Selecting the prediction returns its coordinates and place ID without saving a routine. Screenshots contain test locations, not the user's workplace.
- Routine instrumentation covers persisted state, duplicate weekday claims, Stop versus an in-flight write, expired Places geometry, confirmed exit, return cancellation, screen-off expiry in forced Doze, and a real exact alarm starting verification from the background. An outside check makes no departure requests and never promotes its checking notification.
- Unit tests cover weekday/DST scheduling, presence uncertainty, exit hysteresis, monotonic deadlines, Google coordinate retention and notification wake boundaries. Build and lint pass.

Verification: 24 unit tests and targeted settings, journey, address and native permission checks pass. Live reverse geocoding and native Maps/Places selection with a 25 m radius pass separately. The original 50-test fixture suite and recovery regression passed before this settings refinement.

## Captures

| Capture | Evidence |
| --- | --- |
| [Settings, light](settings-hub-light.png) | Journey summary, routine fields and notification controls |
| [Settings, dark and large text](settings-hub-dark-large.png) | Hierarchy, wrapping and contrast |
| [Routine, dark](routine-dark.png) | Address, configured values and next verification |
| [Missing background access](settings-missing-background.png) | Integrated permission action |
| [System location permission page](background-location-permission.png) | Direct native handoff to Allow all the time |
| [Native map](google-map-picker.png) | Loaded tiles, draggable pin and work radius |
| [Native search](google-search-results.png) | Live Places predictions for a public station |

Long-day battery use and OEM background restrictions on the Samsung handset still need real-world observation. Emulator forced-idle checks do not establish handset reliability. No personal handset data was changed.
