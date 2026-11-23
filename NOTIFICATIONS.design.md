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

## Leave-by countdown extension

An optional persistent setting changes countdown meaning only during automatic sessions confirmed at work, including Start now. The leading timer says **Partir dans**, paired with its actual train time labeled **Train à**; following rows show **Train de HH:mm · Partir dans X min**, left-aligned without seconds or platform. AOD uses minute countdowns. Native details and AOD carry the same meaning. Leave-by timers are planning estimates based on the latest known train times, with a refresh warning for older/theoretical/failed data; ordinary train-departure timers still require fresh predictions. Leave-by time subtracts the session travel duration and a fixed 2-minute margin. Trains drop out at the cutoff; none catchable leaves an explicit message and active monitoring. Confirmed exit restores the existing departure presentation; returning inside reapplies the saved option. Keep the current native promotion and Samsung expanded-view boundary.

Use a walking small icon during leave-by mode and retain train icon behavior otherwise. Keep the compact pill on leave-by minutes. The locked work-mode native title is **Partir dans X min**, with train time, platform and available status underneath; the unlocked title is only **X min**. The unlocked chip retains its critical minute countdown; the locked work capsule omits critical text so its subtitle shows train details. Ordinary unlocked titles show **Dans X min**.

In leave-by mode, lead with **Partir dans** and a large ticking timer, paired with **Train de HH:mm**. Keep **Partir dans** for uncertain predictions and retain the warning. Keep this layout through refresh failures instead of reverting to a large train clock. The native locked capsule carries the remaining minutes in its title and train details in its subtitle, with no route-title fallback while a planning time is known. Empty states show no invented countdown.

Work-mode native titles depend on keyguard state: locked uses `Partir dans X min` with train details underneath; unlocked uses only `X min` so Samsung’s status chip cannot truncate the action wording and hide the time. Keep critical minutes on the unlocked notification, omit them on the locked work capsule, and rebuild on unlock/lock transitions. The expanded card retains its explicit `Partir dans` caption in both states.
