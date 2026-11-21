# Departure notification direction

## Direction contract

THESIS: Follow the next usable departure at a glance, with an expanded comparison of the following services. This is an Operate surface.

OWN-WORLD: Native system decorations and typography; the custom content inherits the app's forest-green panel, lime countdown and line identity. No decorative progress bar or invented journey progress.

STORY: Enable monitoring in settings, glance at the native countdown capsule, expand the lock-screen Now Bar for the custom departure card, or read the native notification center. Tap the notification/card to open the board or use Arrêter to stop monitoring.

FIRST VIEWPORT: The collapsed Now Bar uses Samsung's native icon, line/destination title and countdown with no overlapping custom fragment. Expanded content groups route and line badge above a forest next-departure row, with three unboxed following rows and an explicit Arrêter action below. The card has an opaque theme-aware background and 16dp padding. Platform and status appear only when supplied.

FORM: One native Live Update and one notification ID; on Samsung API 37, only its expanded lock-screen Now Bar uses a custom RemoteViews extra. seed: none (pinned); the user approved the existing custom layout for the expanded lock screen and a less custom notification center, supplying collapsed/expanded phone screenshots. The style selector is removed. Monitoring ends on Stop, dismissal or reboot.

FINISH: Verify framework promotion, the custom expanded Now Bar, the clean native capsule, native notification center, settings and service lifecycle on API 37. Inspect light/dark and large text, record Samsung-specific verification limits and research sources. No shipping raster assets are needed.

## Verified extension

The incumbent custom departure layout and its forest/lime visual system are preserved. Samsung provides the collapsed capsule and the native notification center. The custom expanded Now Bar uses only `android.ongoingActivityNoti.nowbarExpandRemoteView`; ordinary Android custom notification fields remain null, and the separate Samsung style/compact/shade extras are omitted.

Physical testing on the SM-S948B confirmed the hybrid: native notification-center details and Stop, a clean lock-screen capsule, and the padded custom expanded card with a second-resolution chronometer and explicit Stop. Native critical text updates at minute boundaries. Stale, failed, or theoretical predictions remove the custom live view and live countdown, retaining a usable native notification.

Samsung display still depends on the tested phone's existing developer override. This private expanded-view field is a firmware-dependent extension, not a public compatibility contract. Phone captures remain outside the repository. TalkBack and long idle behavior remain separate hardware checks. Evidence and limits are recorded in artifacts/notifications-samsung-merge-verification.md and docs/notifications.md.
