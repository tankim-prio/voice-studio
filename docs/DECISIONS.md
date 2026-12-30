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

## 2026-12-08 — Project Studio data: Room
Projects, characters, scenes and dialogues are stored with Room 2.7.2 (+ KSP), Apache 2.0, AndroidX.
Choices are stored as fixed storage IDs (e.g. `simultaneous`), never as display text, so wording and
language can change without touching data. The schema is exported to `app/schemas/` so later updates
can add proper migrations; the database is never wiped on update. A dialogue's speakers live in their own
table (dialogue ↔ character), which the automatic timeline will read in step 4.

## 2026-12-08 — Deleting safely
Everything that deletes asks first (red Delete). Deleting a project or scene removes everything inside it.
A character that still speaks in a dialogue cannot be deleted (the database also refuses it), so recorded
takes can never lose their speaker. Writes run on an app-wide scope so leaving a screen never cuts a save short.

## 2026-12-08 — Reordering with arrows
Scenes and dialogues are reordered with up/down arrow buttons instead of drag-and-drop for now: they work
with TalkBack, need no extra library and cannot be triggered by accident while scrolling. Drag handles can
be added later. Numbers (Scene 01, Dialogue 01) always follow the current order.

## 2026-12-09 — Recording and takes
- Takes are written as 48 kHz 32-bit float WAV whatever the phone captures (float or 16-bit), so nothing is lost
  and later processing has headroom. 44.1 kHz-only phones are resampled once with a windowed-sinc filter.
- Platform noise suppression, AGC and echo cancellation are switched off; the UNPROCESSED source is preferred.
- A take being recorded is a `.wav.part` file with a `.meta` file beside it, its header updated every second,
  so a crash loses at most about one second. Recovery runs at start-up.
- Recording stops (and the take is saved) when the app is left: background recording needs a foreground
  service and notification, deferred to a later step.
- Bluetooth microphones are not offered (narrow-band, poor quality for voice work).
- The recording session lives in `AppContainer`, not in a screen, so a take is always finished and saved.

## 2026-12-09 — Timeline, confirm and export
- Arrangement is computed from the database every time (positions in samples), never stored, so it is always
  consistent with the chosen takes, gap and trim setting.
- Confirm renders the scene to an internal float WAV with a safety gain that only lowers the level to −1 dBFS.
  Any later change (take, clip, gap, trim, voice settings) makes the scene "In progress" again.
- Export uses the Storage Access Framework (no storage permission). Individual character tracks share one
  gain so they still add up to the mix. Export is WAV only in this version; FLAC/AAC/MP3 come with the export step.
- Voice settings are EQ (bass shelf 150 Hz, mid peak 1 kHz, treble shelf 5 kHz) and level only, applied the
  same way in preview, timeline and export. Pitch/formant/speed need the audio engine (later step).
- No new third-party dependency: decoding uses Android's MediaExtractor/MediaCodec, pictures use ImageDecoder.


## 2026-12-09 — Edit Studio
- **Storage:** each edit is a folder `files/studio/edits/<id>/` with `edit.json` (own small JSON codec, versioned)
  and its imported audio as 48 kHz float WAV in `sources/`. No database table: edits are self-contained, easy
  to back up and cannot break the Project Studio database.
- **Non-destructive:** clips point into sources; effects are parameters. Clips that need heavy processing
  (speed, pitch, reverse, voice, spectral) are rendered once into a cache keyed by a hash of their settings;
  everything else (track/master effects, volume, pan, fades) is mixed live, latency-compensated. Preview and
  export use the same mixer.
- **Undo/redo:** whole-project snapshots (the model is small), autosave 400 ms after each change.
- **Export:** WAV 16/24/32-float and FLAC (own encoder) everywhere; AAC (.m4a) via MediaCodec; Opus (.ogg) via
  MediaCodec on Android 10+ only; MP3 via LAME 3.100 (LGPL) compiled with the NDK for arm64-v8a and armeabi-v7a.
  LAME is a separate shared library (`libmp3lame.so`) to meet the LGPL replaceability obligation. MP3 is not
  available on x86 emulators (no ABI built) — phones only, as agreed.
- **No AI:** voice changer, vocal reduce/isolate, noise reduction, pitch correction and spectral repair are
  classic DSP. Vocal isolate only works on stereo studio mixes; results depend on the recording.
- **Editor layout:** one screen without page scrolling; horizontal toolbar → one tool panel with A/B, reset and
  apply. Tool panels scroll internally only on very small screens.
- **Batch processing:** files are imported into a temporary hidden edit, processed with a preset as master
  effects and written to a chosen folder; the temporary copies are deleted afterwards.
- **Owner decisions:** text size only Small/Medium/Large (90/100/120 %); day-mode main buttons black; status
  colours yellow (working) / green (done) / red (problem), always with words.

## 2026-12-12 — Room tone and automatic noise removal
- **Room tone, once per scene:** 20 s (owner's choice, instead of 10–15 s) of the silent room, recorded before
  the first take. The first and last 0.5 s are ignored (tap, breath). It is required for every scene (owner's
  decision after testing; the Skip button was removed, and a scene skipped in an earlier test version is asked
  again). It can be recorded again from the timeline; a new one only replaces the old one when it is complete.
- **Stored as files, not in the database:** `scenes/<id>/roomtone/room-tone.wav` + `room-tone.properties`.
  Avoids a Room migration (only schema 1 is committed); deleting a scene deletes its folder.
- **Noise removal:** the existing spectral noise reduction with the room tone as its noise profile (more reliable
  than guessing the noise from the takes). Strength Off / Light 6 dB / Medium 12 dB / Strong 18 dB; default
  Medium as a gentle starting point. The look-ahead is compensated so a cleaned take keeps its exact length and
  timing. Cleaned takes are a cache in `scenes/<id>/clean/<takeId>_<roomtone>-<level>.wav`, made once and used by
  preview, Confirm, project playback and export alike; originals are never changed. Changing the room tone or
  strength makes a confirmed scene "In progress" again.
- **Live meter before recording:** the recorder can open the microphone only for the meter (nothing is written,
  no audio focus, so other apps keep playing). It runs while the recording screen is visible and idle; starting a
  take, the microphone test or leaving the screen closes it. Android shows its microphone indicator meanwhile.
- **Recording screen:** one screen without page scrolling (owner's decision after testing; the earlier scroll
  fallback was removed). The script box takes the space that is left and scrolls inside itself. The timer sits in
  the status row; the listen row (play the chosen take, round-arrow button with the number of takes) shows when
  not recording; Previous / Next are arrow buttons at both ends of the control row.
- **Countdown 2, 1** before every take and the room tone (owner's choice, was 3, 2, 1).

## 2026-12-12 — Clip trim on the timeline
- **Owner's request:** cut the silence or noise at the start or end of a clip, on every dialogue's clip.
- **Gesture:** hold a clip (Android's normal long press, with a vibration) → it shows yellow handles at both
  ends and the whole take faded behind it; dragging a handle moves that end, letting go saves; "Whole clip"
  brings everything back; "Done" leaves trim mode. TalkBack offers the same as a long-click action.
- **Rule:** at least 0.1 s of a take always remains. A clip the user trimmed uses that trim; the scene's
  automatic silence trimming only applies to clips the user has not trimmed. The arrangement uses the trimmed
  length, so the clips after it move up and nothing overlaps. Changing a trim makes a finished scene
  "In progress" until it is exported again.
- **Storage:** `scenes/<id>/trims.properties` (take id = start,end in samples), written via a temporary file,
  like the room tone: no database migration is needed (only schema 1 is committed, so an automatic migration to
  a new version could not be generated safely). A trim belongs to a take, so choosing another take shows that
  take's own trim. The take file is never changed.

## 2026-12-12 — After recording: timeline, noise graph, export and the finished scene
- **Owner's request (phone video):** after the last dialogue nothing showed the next step. Now a full-width
  "All N recorded · Next: Timeline" button appears on the recording screen, and › on the last speaker opens
  the timeline.
- **Timeline order:** timeline, then the noise card (room tone level, a 48-band frequency graph of the room tone
  measured from the recording, the strongest frequency, Listen, strength), then arrangement, then Export.
- **Export = Confirm:** one Export button removes the noise, applies the automatic volume, joins the takes into
  the scene file (this is the former Confirm) and opens the finished-scene screen. One step less for beginners.
- **Finished scene:** lists what was done (honestly shows when noise removal or automatic volume is off), plays
  the scene file, and downloads WAV / FLAC (24 or 16-bit), MP3 (LAME), M4A (AAC) or Opus at 48 kHz, the
  scene's own rate (no resampling). The formats reuse the Edit Studio's encoders; a format the phone cannot
  encode is not offered. Saved through the system file picker (no storage permission), then Share.

## 2026-12-12 — Microphone mode and automatic volume
- **Problem (owner's phone test):** takes played back far too quietly, even at full phone volume, while other
  apps recorded at a normal level. Cause: the raw UNPROCESSED input with the phone's automatic gain switched
  off is very quiet on many phones, and the app played takes exactly as recorded.
- **Microphone mode:** Normal (default, owner's decision) opens the phone's normal MIC input, as other recording
  apps do, and leaves the phone's own processing as the phone sets it; falls back to VOICE_RECOGNITION. Studio
  keeps the earlier raw input for those who want it. The app does not force the platform AGC effect on: its
  level changes would also make the room tone (noise profile) differ from the takes.
- **Automatic volume:** each take is measured once (BS.1770 loudness with gates, sample peak) and gets one fixed
  gain towards −18 LUFS (blueprint dialogue level), limited so the peak stays at or below −1 dBFS (no
  distortion, so a take with strong peaks stays a little below the target), at most +30 / −12 dB, nothing for
  silence. One gain per take keeps the natural dynamics (no pumping). Applied as clip volume in take playback,
  timeline preview, Confirm, project playback and export, and as clip gain when a scene is imported into the
  Edit Studio; measured after noise removal. The microphone test plays the real level. On by default, can be
  switched off in Settings. Originals are never changed.

## 2026-12-12 — Finishing a scene step by step
- **Owner's decision:** finishing a scene is a row of screens, not one long page: 1 Timeline (preview, clip
  sheet, trim) → 2 Background noise (room tone graph and strength, unchanged) → 3 Arrangement (gap, default
  0.00 s, and trim silence, unchanged) → 4 Export → finished scene. Each step shows "Step n of 4" and has
  Continue fixed at the bottom; Continue on the timeline needs every take. Back goes one step back.
- **Done** on the finished scene returns to that scene's screen, closing the steps.
- **Scene screen:** "Record again" is renamed "Edit" (same place: the recorder); from there every step can be
  done again.
- **Recorder:** the › button stays off until the current speaker has a take; then it turns solid (white at
  night, black by day, the app's main-button colours) so it is clearly the next tap. On the last speaker it
  opens the timeline once every take is recorded.
- **Update after the owner's phone test (same day):** the scene screen keeps only Timeline and Edit (no Export,
  no "Create the next scene", no notes, no "Editing the audio" notice); Add sits in the middle; dialogues are
  listed newest first (Dialogue 01 at the bottom, arrows move as seen), while recording keeps 1, 2, 3. The
  noise step drops "Record room tone again" and its hint and fits one screen. Step 4 is **Render**; only
  after rendering does **Export** appear, which opens the finished scene. The finished scene fits one screen
  (short status marks, one row per choice) and **Done** goes to the project's scene list.
- **Second update (owner's phone test):** Start recording on the scene screen is yellow at night and black
  by day (the round Record button in the recorder stays red). Each recorded dialogue has ▶ left of its menu,
  playing its chosen takes as in the scene. Room tone: no automatic start and no countdown; Start records at
  once, for **15 s** (was 20 s; 3 s is still the minimum for a profile). The separate Render step is merged
  into Arrangement: Render replaces Continue there, then Export opens the finished scene (3 steps).
- **Third update:** a rendered scene shows ▶ (plays the rendered file) and ⬇ (saves it straight away as WAV
  24-bit through the system file picker) beside its menu; other formats stay in Export. On Arrangement, a
  render that is still up to date shows Export plus Render again; after any change only Render (the old file
  no longer matches). The dialogue ▶ plays the takes as placed on the timeline, trims included.

## 2026-12-12 — Loudness-coloured waveforms and multi-clip Join
- **Waveforms** (owner's sample): thin mirrored bars coloured by loudness on a −40…0 dBFS scale, green → yellow
  → orange → red → pink, in the recorder, scene timeline, Edit Studio timeline and overview. The part of a take
  still to play is dimmed. Colour is extra information only; levels are also shown in words and meters.
- **Join in the Edit Studio:** holding a clip for 1 s (vibration) starts selection mode; taps add or remove clips.
  Touching pieces of one recording join without new audio as before; any other selection of clips on one track
  is mixed (clip effects, fades and gain included; track settings left to the track) into one new 32-bit float
  WAV source and replaces them as one clip. Gaps stay silent. Undo restores the clips.
- **Update:** Edit Studio clips use a peak waveform instead (owner's sample, editor style): one line per
  pixel in mint green #45D69A, a smooth filled shape. The coloured bars stay in the overview above Play, whose
  view box and playhead are now white at night (dark by day).

- 2026-12-13 — Edit Studio tracks (owner's request): taller tracks (100 dp) and a taller overview; the overview's
  playhead line is red inside the white view box. An empty lane is always shown below the last track; dropping a
  dragged clip there makes a new track (one undo step), so any number of tracks can be made. Lanes scroll up and
  down, and also scroll by themselves while a clip is dragged near the top or bottom edge.

- 2026-12-13 — Owner's decisions: the app is renamed **VoiceNest** (display name only; application ID unchanged,
  so it installs as an update). New logo "Voice egg" (white egg with wave bars in a navy nest on yellow #F2C14E) as
  vector drawables for the launcher, themed icon, splash and the in-app brand mark — no bitmaps, no size cost.
  Settings: language and text size are one-tap segmented choices (no sheets, no Apply); the microphone mode
  shows only "Normal" / "Studio" without the explanation lines.

- 2026-12-13 — Owner's clean-up: no tagline on Home, no intro line on Edit Studio, Settings shows titles only
  ("Default" without the bracket). Edit Studio: the overview playhead is yellow and drawn under the white view box,
  the transport row sits lower; tracks have coloured name pills (tap = Mute / Solo menu, "M"/"S" shown when on),
  shaded alternate lanes, rounded clips with a name strip, clips in the track's colour (track 1 stays mint).
  Recording Studio: the live waveform and meter run only while recording (the mic stays closed otherwise);
  Mic test checks the level beforehand.

- 2026-12-13 — Owner's decisions: a 2 s opening animation built from the logo (nest draws, egg drops in with a
  bounce, voice bars grow, name fades in), drawn in Compose code — no image/video/Lottie files or new libraries;
  once per app start, tap to skip. By day all waveforms (meters, takes, timeline, Edit Studio clips and overview)
  are drawn in the dark text colour #172338 for contrast; the coloured loudness bars stay at night.
- 2026-12-13 — Owner: the opening animation lasts 3 s.

- 2026-12-14 — Owner: Settings › "Set mic" lists every connected microphone by the name the device reports
  (phone, wired, USB and now Bluetooth, marked "low quality"); the choice is saved by kind + name (system ids change
  on re-plug) and used for recording and the mic test; the recorder's ⚙ still changes it for one session. If the
  chosen mic is removed, a recording stops and keeps its take, and a dialog offers the phone's microphone.
  Bluetooth input is routed with setCommunicationDevice (Android 12+) or SCO (older); this needs only the normal
  install-time permissions MODIFY_AUDIO_SETTINGS and BLUETOOTH (≤ Android 11) — no prompt, no network.
- 2026-12-14 — Set mic shows every input the phone reports (line-in, digital, unknown USB audio as "External microphone"), refreshes live while open, and labels Bluetooth as "Bluetooth · name · low quality".

## Scene flow refinements (owner, 2026-12-16)
- Changing a dialogue's speaker hands the old speaker's takes to the new one (no takes lost, no warning).
- When every dialogue is recorded, Next and a small top "Timeline ›" button go straight to the timeline; the bottom bar is gone.
- The room-tone step offers "Capture noise" to record the room again.
- The result screen shows Done only after the scene is saved; Save and More options then step aside.
- Each dialogue on the scene screen has a mic button that opens recording for it.

## Security and Play Store readiness (owner, 2026-12-30)
- About shows a privacy statement and the LGPL notice for LAME; `docs/PRIVACY_POLICY.md` is the policy to publish.
- The recording session catches unexpected errors so Record never silently does nothing.
- GitHub Actions are pinned to commit hashes (supply-chain safety). Owner steps: `docs/PLAY_STORE_CHECKLIST.md`.

## Backup, help and background recording (owner, 2026-12-30)
- Backup is one ZIP (manifest + database + files/studio without caches) written through the system file picker, so
  no storage permission and no upload. Restore accepts only our own format and folders (zip-slip checked), stops
  before the phone is full, unpacks to a staging folder and swaps it in at the next start before Room opens; the old
  data is kept until the swap succeeds. App settings are not part of the backup.
- Background recording uses a `microphone` foreground service (FOREGROUND_SERVICE_MICROPHONE) started when a take
  starts in the foreground; it shows an ongoing notification with Stop. If Android refuses, the old rule applies
  (the take is saved when the app is left). POST_NOTIFICATIONS is asked once per run before a take; recording works without it.
- Help & guide is plain text topics in both languages (no web content, no internet).
