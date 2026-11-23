---
name: To the Home
description: A native, glanceable Transilien departure board
colors:
  forest: "#193E30"
  lime: "#D6ECA2"
  line-j: "#D6E579"
  background: "#F3F5F1"
  ink: "#192A25"
  secondary-ink: "#516158"
  divider: "#D8DFD5"
  dark-background: "#111C18"
  dark-ink: "#E4EBE0"
typography:
  departure:
    fontFamily: Android system sans
    fontSize: 58sp
    fontWeight: 600
    lineHeight: 64sp
    letterSpacing: -2sp
  station:
    fontFamily: Android system sans
    fontSize: 29sp
    fontWeight: 700
    lineHeight: 34sp
  body:
    fontFamily: Android system sans
    fontSize: 16sp
    lineHeight: 24sp
rounded:
  surface: 16dp
  notice: 12dp
  line-marker: 9dp
spacing:
  small: 8dp
  medium: 16dp
  large: 24dp
components:
  next-departure:
    backgroundColor: "{colors.forest}"
    textColor: "#FFFFFF"
    rounded: "{rounded.surface}"
    padding: 24dp
---

# Design System: To the Home

## Overview
A restrained native Android interface for checking a familiar journey quickly. The signature is a forest-green next-departure panel with a lime countdown, followed by aligned timetable rows. These decisions were inferred from the brief and verified against the emulator; no visual preferences were requested from the user.

## Colors
Use semantic Material roles from `ui/theme/Theme.kt` for the shell, supporting text, errors and dividers. Keep the next-departure panel forest green in both themes. Line J has its own yellow-green identity marker. Status is always expressed in words, never through color alone.

## Typography
Use native system sans for Android familiarity and font scaling. Departure time: 58sp / 64sp, semibold. Station: 29sp / 34sp, bold. Following times: 26sp semibold. Section heading: 20sp semibold. Supporting copy: 12–16sp. Do not use decorative display typography on the operational board.

## Layout
One scrolling column, safe system insets, 24dp side margins, maximum content width 600dp. Closely related metadata stays grouped; sections separate by 24-32dp. The fixed-route header uses a 16dp station-to-direction gap, 24dp before its divider, and 12dp gaps around the section title. The section title and secondary date wrap naturally when space is limited. No bottom navigation for a single screen.

## Elevation & Depth
Tonal separation and thin dividers provide hierarchy. Containers have no decorative shadows.

## Shapes
16dp rounding for the next train and empty state; 12dp for error notices; 9dp for the line marker. Departure rows remain unboxed.

## Components
Settings use three groups: a compact **Mon trajet** summary opening the existing explicit-save journey editor, **Départ automatique** with immediate confirmed edits, and **Notifications** for manual monitoring/system controls. Use native Material rows with 16dp vertical padding, 8dp between headings and content, 24dp between sections, and a single divider between groups. Keep the page at 24dp side margins. A single weekday switch controls the routine; the current session has a separate Stop action. Show missing permissions in an integrated tonal panel with one explicit filled action. Omit explanatory paragraphs; retain the next check as the only supporting note. Display the work address (street number, street, city) and radius as values. Keep work location, time and station duration readable when automation is off. The native map shows a pin and a radius circle, with a discrete slider offering 25, 50, 75, 100, 150, 200 and 500 m; Places search opens separately. Center the board's settings icon vertically beside the station name.

The screen starts with the station and direction, without an app-brand header. The leading train groups Paris departure time and platform in one wrapping row, with the supplied mission above. Its optional countdown and fresh status share a compact supporting row. Omit the extra train number, generic estimate labels and placeholder mission. The card and following rows omit uncertainty labels; other timing statuses remain visible when fresh, and request failures keep their warning above the card. Cancellation rows use struck-through scheduled time and explicit "Supprimé" text. Empty and failed requests use distinct messages. The refresh control is a standard Material text button with a 48dp touch target and a 60-second cooldown that restarts after an immediate fetch for a changed journey; the footer shows a live countdown until the next refresh, or retry after errors. Hide the refresh button during requests and cooldowns. Show only the station name in the board header, keeping city qualifiers in settings. The footer omits provider/time-zone copy and has no extra divider beneath the timetable.

## Do's and Don'ts
The expanded Now Bar card follows the system lock-screen surface: Samsung owns the background material and corner clipping; the app supplies transparent content with 16dp horizontal and 12dp vertical insets, system typography and a restrained line badge. Keep departure time/countdown prominent without a nested branded panel. Group three following departures together with Stop beside them in the same footer; retain its rounded 48dp target. The native unlocked pill shows only minutes remaining to the latest known train, including when live timing is unavailable; uncertainty remains visible in the notification warning. With no known train it shows an em dash. On AOD retain the full timetable, use the system ambient surface and muted monochrome text, remove badge/action fills and show remaining minutes rather than ticking seconds. This notification surface is independent of the board's forest/lime panel and app light/dark theme. An active monitoring session stays promoted during refresh problems; hide unreliable countdowns and show an explicit warning.

Only fresh predictions show a departure countdown. Stale data and failed requests keep absolute times without countdowns or estimate text. Theoretical times do not show a live countdown. Label the remaining timetable "Autres départs" because cancellations can precede the highlighted usable train.
The next-train panel shows "Prévu à HH:mm" only when the supplied scheduled clock time differs from the large departure time. Missing countdowns or statuses leave no reserved row or spacer. Never fill missing data with generic supporting copy or repeat the displayed time.

Keep the next usable departure visually dominant. Preserve theoretical/predicted distinctions and hide stale timing statuses. Do not infer zero delay from missing information. Avoid adding screens, controls or visual ornament without a real task.

For work leave-by mode, keep the leave countdown visually dominant and the associated **Train de HH:mm** beside it. Known times retain planning countdowns during old/theoretical/failed updates, always labeled **Partir dans** with the warning retained. This exception does not change freshness requirements for ordinary train-departure countdowns. The pill stays on leave-by minutes, and all mode/state changes explicitly reset the alternate heading and timer visibility.
