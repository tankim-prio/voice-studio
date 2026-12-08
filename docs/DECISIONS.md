# Decisions

## 2026-12-08 — Native Kotlin + Jetpack Compose instead of React/Capacitor
The blueprint's Part 25 proposed React + Capacitor. The owner chose to build exactly like the existing
Vokal TTS app: native Kotlin + Jetpack Compose, compiled on GitHub Actions. Reasons: a proven, working
cloud build with no Android Studio; low-latency, reliable native audio (AudioRecord) for the quality
requirement; one language for UI and audio code. All functional, visual and audio requirements of the
blueprint remain in force.

## 2026-12-08 — Separate app identity
Application ID `io.github.tankimprio.audioproduction` and a separate signing key, so Voice Studio never
replaces or interferes with Vokal TTS (`io.github.tankimprio.voicestudio`) on the phone.

## 2026-12-08 — Home screen
Home shows the two studio cards (Project Studio, Edit Studio) and Recent projects, as in blueprint Part 09
and UI reference Appendix 01. Part 41's "New Project / Quick Record / Edit Audio" shortcuts can be added
once those features exist (no buttons for features that do not work yet). Four bottom tabs:
Home, Projects, Edit Studio, Settings.

## 2026-12-08 — Colours
Blueprint hex values are used as given. Two adjustments keep text readable (WCAG AA 4.5 : 1):
on navy, links/selection use a lighter blue (#8DB2EC) because #254E87 on #0B1425 is only 2.2 : 1
(filled blue buttons with white text stay #254E87); neutral #718096 is decorative only, secondary text
uses #4E5868 (day) / #A9B5C8 (night).

## 2026-12-08 — Dependencies for the foundation
Only AndroidX, Compose/Material 3 and DataStore (all Apache 2.0) — the same set as Vokal TTS.
No icon library: icons are drawn in code to keep the APK small.
