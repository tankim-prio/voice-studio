# CLAUDE.md — Permanent project requirements for Voice Studio

Read this file and `PROJECT_STATUS.md` at the start of every session. The owner's full specification is the
"Voice Studio — Master Blueprint (Updated)" PDF (Parts 01–42 + 10 UI reference images); this file is the
condensed, binding summary plus the owner's later decisions. Written requirements beat the mock-up images.

## 1. What we are building
- **App name:** VoiceNest (owner renamed it 2026-12-13; logo "Voice egg"; display name only in `app/src/main/res/values*/strings.xml` → `app_name`).
- **Application ID:** `io.github.tankimprio.audioproduction` — never change it after a Play Store release.
  It is deliberately different from the owner's other app, **Vokal TTS** (`io.github.tankimprio.voicestudio`,
  repo `tankim-prio/Vokal-TTS`). The two apps are completely separate: never share code by dependency, data,
  signing key or application ID. Vokal TTS only served as the model for the build process.
- **Android phones only**, portrait, offline-first. No tablet layout, no desktop, no web version.
- Two studios:
  - **Project Studio:** Project → Characters (+ voice profile) → Scenes → Dialogues (auto-numbered; Single or
    Simultaneous speakers) → record each speaker's take → automatic arrangement → timeline preview → Confirm →
    completed scene (re-openable, re-editable) → export.
  - **Edit Studio:** import / from projects / create fast → CapCut-style multi-track timeline, horizontal toolbar,
    one bottom sheet per tool → clean, mix, master → export. No project required.
- **Automatic arrangement rule (core):** next group starts at previous group end + gap (default gap 0.00 s).
  Single group duration = its clip; simultaneous group = all clips start together on separate tracks, duration =
  longest clip. Reference test: Rafi 0–3 s, Tuhin 3–5 s, Kuddus 5–9 s, Mim 9–11 s + Rafi 9–12 s → total 12 s.
  Positions are stored in samples, never rounded seconds.
- **No AI in V1.** Voice changes are traditional DSP (pitch/formant/EQ). RVC, TTS, AI isolation: later, optional.

## 2. Owner, environment and working rules
- Owner: beginner developer; talks in Bangla. Explain simply, step by step, with direct links.
- **Ask the owner's permission before starting every step** and before anything outward-facing.
- Owner PC: Windows 10, Intel i3, 8 GB RAM, no GPU → never require Android Studio, an emulator or a heavy local setup.
- All Android builds run on **GitHub Actions**. The Claude workspace cannot reach Google's Maven repository, so
  an Android build can only be verified there. Never claim a build or test passed without a real Actions run.
- Claude can only create *private* repositories; the owner switches visibility in GitHub settings.
  Repository secrets (signing key) are added by the owner (docs/BUILD.md).

## 3. Budget — $0 (hard constraint)
No paid APIs, servers, GPUs, subscriptions, paid libraries/assets, larger runners or billable overages.
Google Play registration (US$25) is a separate, future, owner-approved expense.
Every dependency must have a licence that allows free use and distribution; record it in `docs/DECISIONS.md`
and `THIRD_PARTY_NOTICES.md` when added. Beware GPL/commercial-only DSP libraries (e.g. Rubber Band);
prefer permissive ones (MIT/BSD/Apache) or LGPL with obligations met. MP3 encoding needs LAME (LGPL) — Android has no MP3 encoder.

## 4. Audio quality — the owner's top priority
Input (recording):
- WAV/PCM, **48 kHz, mono**, never lossy. Record as 32-bit float where the phone supports it (headroom), else 16-bit.
- Microphone mode (owner's decision 2026-12-12, after a phone test where raw recordings were far too quiet):
  **Normal** is the default: the phone's normal MIC input, as other recording apps use it (the phone's own
  processing left as the phone sets it). **Studio** stays available in Settings: UNPROCESSED (else
  VOICE_RECOGNITION) with the phone's noise suppression / AGC / echo cancelling switched off.
- **Automatic volume** (on by default, can be switched off): each take gets one fixed gain towards dialogue
  −18 LUFS, never past a −1 dBFS peak, on playback and export only; the original file is untouched.
- Mic test + room-noise check before recording; live peak meter; target peaks about −12 to −6 dBFS;
  immediate clipping warning; support wired/USB microphone selection where the phone allows it.
- The original take is **never modified or deleted automatically**. Retakes never overwrite earlier takes.
Processing and output:
- Process in 32-bit float; never resample or re-encode unless needed; dither when reducing to 16-bit.
- Non-destructive editing: effects are parameters on top of the untouched original; preview and export use the same chain.
- Balanced preset starting points: gentle denoise, high-pass 70–80 Hz if needed, EQ 0 dB, ~2:1 compression
  (2–4 dB gain reduction), dialogue −18 LUFS, final true peak −1 dBTP, creative effects off, A/B preview.
  These are starting points to tune with real recordings, not guarantees.
- Default export: WAV 48 kHz 24-bit. Lossy formats (AAC/MP3) only at the final export step.
- Be honest: the app cannot turn a poor microphone or noisy room into studio quality.

## 5. Design (blueprint Part 03, 16, 41)
- Night: background #0B1425, cards #152238, text #EDF2FA. Day: background #EDE2CF, cards #F4EBDD, text #172338.
- Blue #254E87 for Create/Save/Continue/Confirm/Export/Apply. Red #DC3545 only for Record and destructive Delete.
  Success #288B62, warning #D1A04A, neutral #718096 (decorative only — too low contrast for text). No purple/neon/gradients.
- Global sun/moon toggle on every screen, persisted. Four bottom tabs: Home, Projects, Edit Studio, Settings.
- Language: Default / English / বাংলা (Default follows the phone; anything but Bangla → English), one-tap choice in Settings (owner 2026-12-13).
  All UI text in `values/` AND `values-bn/` (lint fails on a missing translation). User content is never translated.
- Text size: Small / Medium / Large = 90 / 100 / 120 % (owner's decision; default Medium) on top of the phone's
  font scale; layout must not break.
- Owner's colour decision 2026-12-12: at night the accent is warm yellow #F2C14E (main buttons with dark text,
  selections, playhead, links) instead of blue; each character has its own initials colour (8-colour set by its
  place in the project, no purple), also used for its timeline lane at night.
- Owner's later colour decisions: day-mode main buttons are black; status colours are yellow = working,
  green = done, red = problem (always with a word, never colour alone).
- 48 dp touch targets, content descriptions, never colour-only status, TalkBack-friendly.
- Advanced controls never crowd beginners: horizontal toolbar → one tool's bottom sheet (slider, value, preview, reset, apply).
- Edit Studio editor is one screen without page scrolling (CapCut style): top bar, preview, timeline, toolbar or one tool panel.

## 6. Honesty rules (no fake functionality)
Never show a tool, progress, quality score or result that is not real. Unbuilt parts show an honest "coming in a
later update" notice. Status words: **Completed, Tested, Partially implemented, Planned, Blocked, Deferred.**

## 7. Architecture and conventions (same model as Vokal TTS)
- Kotlin, Jetpack Compose, Material 3, Coroutines/StateFlow, ViewModel, DataStore; Room (from the project step),
  AudioRecord / AudioTrack (or Media3), WorkManager, Storage Access Framework / Photo Picker.
- Modules: `:app` (Android UI + platform code), `:core:domain` (pure Kotlin rules with fast JVM unit tests:
  timeline maths, durations, settings bounds, DSP maths where possible).
- Manual dependency injection through `data/AppContainer`. No heavy work on the main thread. No personal data in logs.
- Own line icons in `ui/icons/StudioIcons.kt` (no icon library). Justify every new dependency in `docs/DECISIONS.md`.
- Permissions only when needed, requested in context (microphone when recording starts). No INTERNET permission in V1.

## 8. Build process
- Workflow `.github/workflows/android-build.yml`: unit tests → optimised release APK (R8) signed with the permanent
  key from secrets `VS_KEYSTORE_BASE64` / `VS_KEYSTORE_PASSWORD` (alias `voicestudio`) → artifact `voice-studio-apk`
  → lint. Without the secrets a debug APK (`voice-studio-debug-apk`) is built instead.
- Version code = 100 + GitHub run number, so every APK installs as an update. Docs-only changes skip the build.

## 9. Delivery plan (8 steps, owner approves each one)
1. Foundation: repo, build, theme, language, text size, Home + 4 tabs, settings.
2. Project Studio: projects, characters, scenes, dialogues (single/simultaneous), Room database.
3. Recording: high-quality recorder, meters, waveform, takes, mic/noise test, interruptions.
4. Automatic timeline: sequential + simultaneous arrangement, preview, confirm, scene WAV export.
5. Edit Studio: import, multi-track timeline, zoom/snap/drag, cut/split/trim, undo/redo, toolbar + sheets.
6. Audio engine: noise reduction, EQ, dynamics, pitch/speed, effects, mixer, Balanced preset, A/B.
7. Export & finishing: WAV/FLAC/AAC (+MP3), library, backup/restore, help/tutorial, performance.
8. Real-device testing and release.

## 10. Session routine
1. Read CLAUDE.md and PROJECT_STATUS.md. 2. Continue the first unfinished task; never replace working code.
3. Commit in meaningful checkpoints (Conventional Commits, e.g. `feat(ui): …`); record decisions in `docs/DECISIONS.md`.
4. Update PROJECT_STATUS.md with real build/test results, blockers and owner actions before ending.
5. After the first commit, work on `feat/…`, `fix/…`, `docs/…` branches and merge via pull requests.
   Never use internal planning labels such as "Phase N" in commits, branches, PRs, code or documents.
