# Departure notification direction

## Direction contract

THESIS: Follow the next usable departure at a glance, with an expanded comparison of the following services. This is an Operate surface.

OWN-WORLD: Native system decorations and typography; the custom content inherits the app's forest-green panel, lime countdown and line identity. No decorative progress bar or invented journey progress.

STORY: Enable monitoring in settings, compare Native / Now Bar with Personnalisée, glance at the countdown, expand for alternatives, tap to open the board or stop monitoring.

FIRST VIEWPORT: Compact content groups the line, journey and next departure. Expanded custom content puts route above a forest next-departure row, with three unboxed following rows below. Platform and status appear only when supplied.

FORM: Two renderers share one feed and one notification ID. seed: none (pinned); approved direction: native Live Update and custom notification, selectable in settings. Monitoring ends on Stop, dismissal or reboot.

FINISH: Verify both renderers, settings and service lifecycle on API 37, inspect light/dark and large text, record Samsung-specific verification limits and research sources. No shipping raster assets are needed.

## Verified extension

The initial API 37 template/settings finish review returned **ship** within its emulator scope. Both renderers, compact/expanded custom content, long routes, cancellations, retained stale times and settings were inspected in light/default and dark/1.3 text configurations.

Physical Samsung testing then found an additional SystemUI allowlist gate despite Android's promoted flag, plus crowded native header text. The native renderer now pairs a line/destination title with rounded-up minutes in critical short text, a bold departure/platform/status row, route and three following times. It updates on minute boundaries; the custom renderer retains its second-resolution chronometer. Native notification controls remain reachable even when the framework says promotion is allowed.

A fresh hardware review found a duplicated lock-screen countdown; the corrected complementary destination/countdown lines were recaptured and that fix was scored resolved, **ship** for the Samsung lock-screen capsule and expanded notification only. Samsung display was verified using its developer test override, not default production eligibility. Phone captures remain outside the repository. Status-bar chip, AOD, TalkBack and long idle behavior are separate hardware checks. Evidence and limits are recorded in artifacts/notifications-verification.md and docs/notifications.md.
