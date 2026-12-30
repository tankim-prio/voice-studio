# Project status

Status words: Completed, Tested, Partially implemented, Planned, Blocked, Deferred.

## Step 1 — Foundation
| Item | Status |
|---|---|
| Repository, Gradle project, GitHub Actions build | Tested — Actions runs succeed (signed release APK) |
| Day / Night theme with sun/moon toggle (saved) | Completed — waiting for the owner's phone test |
| Language: English / বাংলা / Default bottom sheet | Completed — waiting for the owner's phone test |
| Text size 85–140 % bottom sheet with preview | Completed — waiting for the owner's phone test |
| Home (two studio cards, recent projects) + 4 bottom tabs | Completed — waiting for the owner's phone test |
| Settings (language, text size, theme, about) | Completed — waiting for the owner's phone test |
| Permanent signing key (secrets `VS_KEYSTORE_BASE64` / `VS_KEYSTORE_PASSWORD`) | Completed — used by the Actions build |

## Step 2 — Project Studio (branch `feat/project-studio`)
| Item | Status |
|---|---|
| Room database: projects, characters, scenes, dialogues, dialogue speakers (schema v1 exported) | Completed — build verified only on Actions |
| My Projects: create, edit, duplicate (deep copy), delete with confirmation, search, sort | Completed — not yet tested on a phone |
| Project page: details, status, characters and scenes counts, next-step hint | Completed — not yet tested on a phone |
| Characters: name, gender, age group, role; edit; delete blocked while used in a dialogue | Completed — not yet tested on a phone |
| Scenes: auto-numbered (Scene 01…), optional title, reorder, rename, duplicate, delete | Completed — not yet tested on a phone |
| Dialogues: auto-numbered, Single (one speaker) or Together (2+ speakers), optional script, reorder, edit, delete | Completed — not yet tested on a phone |
| Scene counts: dialogues, speakers, takes to record | Completed — not yet tested on a phone |
| Home: three most recently edited projects | Completed — not yet tested on a phone |
| Domain rules + 27 JVM unit tests (names, numbering, ordering, dialogue speakers, status, search/sort) | Tested — passed locally; Actions runs them on every build |
| Phone test of step 2 | Tested — owner reported "everything is fine" |

## Steps 3 + 4 — Recording, automatic timeline, export (branch `feat/project-studio-complete`)
The owner asked to finish the whole Project Studio in one go. Nothing here is tested on a phone yet.

| Item | Status |
|---|---|
| Database v2 (takes, voice profiles, clip settings, scene render) with automatic migration from v1 | Completed — build verified on Actions |
| Recorder: 48 kHz mono, 32-bit float where supported (else 16-bit), UNPROCESSED → VOICE_RECOGNITION → MIC, platform AGC/NS/AEC off, takes stored as float WAV | Completed — not yet tested on a phone |
| Recording Studio: script, live waveform, peak meter with −12…−6 dB target, clipping and room-noise readouts, countdown, pause, Previous / Next / Next speaker | Completed — not yet tested on a phone |
| Takes: never overwritten, numbered, newest chosen, play / choose / delete (confirmed), measured findings, import from an audio file | Completed — not yet tested on a phone |
| Interruptions (call, headphones unplugged, low storage, leaving the app) stop and save the take; crash recovery of unfinished takes at start-up | Completed — not yet tested on a phone |
| Microphone choice (built-in, wired, USB; no Bluetooth) and microphone + room test | Completed — not yet tested on a phone |
| Automatic timeline: sequential + simultaneous arrangement, gap presets / custom, trim silence, lanes per character, real waveforms, zoom, playhead, tap to seek | Completed — arrangement rules unit-tested |
| Clip sheet: choose take, volume, pan, start offset (simultaneous), reset, apply, re-record | Completed — not yet tested on a phone |
| Confirm scene: renders the final scene WAV (float, safety gain to −1 dBFS), status Completed, any change makes it In progress again | Completed — not yet tested on a phone |
| Export WAV: complete scene, each character separately, whole project; 48 / 44.1 kHz, 24 / 16-bit (dither), mono / stereo | Completed — resampler and WAV writer unit-tested |
| Character voice settings: Natural / Warm / Deep / Soft / Bright / Custom, bass / mid / treble / level, A/B preview | Completed — DSP unit-tested |
| Character photos, project cover, characters from other projects | Completed — not yet tested on a phone |
| Scene dashboard, project progress, play whole project, recording settings (countdown, default gap, trim) | Completed — not yet tested on a phone |
| Domain rules: 60 JVM unit tests in total | Tested — passed locally; Actions runs them on every build |
| Pitch / formant / speed, noise reduction, EQ and effects on the mix | Completed — built in the Edit Studio audio engine (see below) |
| FLAC / AAC / MP3 export | Completed — WAV, MP3 (LAME), FLAC, M4A (AAC), Opus |
| Recording in the background (needs a notification service) | Completed — microphone foreground service with Stop (see below) |

## Steps 5–7 — Edit Studio, audio engine, export (branch `feat/edit-studio`)
The owner asked for the complete Edit Studio in one go (all mock-up features plus the 11 missing ones, EN + BN,
no AI, $0). Nothing here is tested on a phone yet.

| Item | Status |
|---|---|
| Settings: text size Small / Medium / Large; day-mode black buttons; yellow / green / red status colours | Completed — not yet tested on a phone |
| DSP library in `:core:domain` (noise reduction, gate, click/hum/breath/plosive/sibilance repair, clipping repair, vocal reduce/isolate, graphic + parametric EQ, filters, compressor, limiter, expander, multiband, normalize, loudness, reverb, echo, delay, distortion, phaser, wah, tremolo, chorus, flanger, ring mod, vocoder, invert, pitch correction, stereo width, spectral repair, pitch/tempo/speed, Paulstretch, generators, loudness meter, analysis) | Tested — 97 JVM unit tests pass locally |
| Edit model, operations (split, delete/ripple, trim, join, crossfade, silence, labels, align, truncate silence…), undo/redo history, JSON storage | Tested — unit tests |
| Live multi-track mixer (mute/solo, volume, pan, auto-duck, track + master effects, latency compensation) | Tested — unit tests; phone test pending |
| Import (audio files, video soundtracks, Project Studio scenes and takes), stereo kept, 60 min limit | Completed — not yet tested on a phone |
| Recording into an edit (overdub, punch-in) | Completed — not yet tested on a phone |
| Editor screen: one screen, preview, overview, transport, timeline (zoom, scrub, drag, trim, move between tracks), toolbar + 22 tool panels, A/B, reset, apply | Completed — not yet tested on a phone |
| Export: WAV 16/24/32f, FLAC, AAC (.m4a), MP3 (LAME), Opus (.ogg, Android 10+); 48/44.1 kHz; mono/stereo; loudness target; mix / selection / each track / each label; share | Completed — FLAC encoder unit-tested; phone test pending |
| Batch processing (many files, one preset, one folder) | Completed — not yet tested on a phone |
| Edit Studio home: new / import / video / projects / record / generate / batch, recent edits (rename, duplicate, delete) | Completed — not yet tested on a phone |
| Android build on Actions (unit tests, signed release APK with MP3 native libraries, lint) | Tested — run 52790473724 succeeded |
| AI features (voice cloning, AI noise removal, TTS) | Deferred — owner's decision: no AI, $0 |

## Room tone, noise removal and one-screen recorder (branch `feat/edit-studio`)
Owner's requests after testing: project page order, room tone per scene with automatic noise removal,
recording screen without scrolling, live input meter before recording.

| Item | Status |
|---|---|
| Project page: project, Characters, Scenes, then Progress (play + export) at the bottom | Completed — not yet tested on a phone |
| Room tone: 20 s of the silent room before the first take of each scene, required (no Skip); countdown 2, 1, meter, Try again / Continue, one screen without scrolling; re-record from the timeline | Completed — not yet tested on a phone |
| Automatic noise removal with the room tone (Off / Light / Medium / Strong, default Medium) in preview, Confirm, project playback and export; originals untouched | Tested — 7 JVM unit tests (length/alignment kept, noise lowered > 8 dB, voice kept); phone test pending |
| Recording screen on one screen without scrolling (only a long script scrolls inside its box): Recorded / Not recorded in green / yellow, listen row (▶ take, time, progress) with a round-arrow takes button and count, controls ‹ Pause Record Mic test › | Completed — not yet tested on a phone |
| Countdown before every take and the room tone: 2, 1 (was 3, 2, 1) | Completed — not yet tested on a phone |
| Fixes: meter scale labels no longer overlap ("−60 dB"); room level says "Measuring…" instead of "—" at first | Completed — not yet tested on a phone |
| Microphone mode in Settings: Normal (default, louder, like other apps) / Studio (raw) | Completed — not yet tested on a phone |
| Recording screen: when every speaker is recorded, a "Next: Timeline" button appears (and › on the last speaker opens the timeline); scene name no longer squeezed to "S…" | Completed — not yet tested on a phone |
| Timeline: noise card right under the timeline with the room tone's frequency graph, strongest frequency, Listen, strength; one Export button (processes and confirms the scene) | Completed — not yet tested on a phone |
| Finished-scene screen: what was done, player, Download as WAV / FLAC (16/24-bit), MP3 / M4A (AAC) / Opus (bitrate choice), Share; separate tracks via the WAV sheet | Completed — not yet tested on a phone |
| Clip trim on the timeline: hold a clip (vibrates), drag the handles at both ends, faded part shows what is left out, "Whole clip" brings it back; later clips move up; used by preview, Export and downloads; originals untouched | Completed — 5 JVM unit tests for the trim rule; not yet tested on a phone |
| Automatic volume (on by default): every take towards −18 LUFS without passing −1 dBFS, in playback, timeline, Confirm and export; originals untouched | Tested — 6 JVM unit tests (BS.1770 reference level, target reached, peak ceiling, limits, silence); phone test pending |
| Live input meter before recording, with dB value and Good / Loud / Clipping in green / yellow / red | Completed — not yet tested on a phone |
| Finishing steps, one screen each: Timeline → Background noise → Arrangement → Export (Continue at the bottom, "Step n of 4"), then the finished scene; Done returns to the scene's screen. Scene screen: "Record again" is now "Edit". Recorder: › stays off until the speaker has a take, then turns solid white (night) / black (day) | Completed — not yet tested on a phone |
| Simpler finishing screens (owner's phone test): scene screen keeps only Timeline + Edit, Add centred, newest dialogue on top; noise step and finished scene fit one screen with fewer words; last step is Render, then Export opens the finished scene; Done returns to the project's scene list | Completed — not yet tested on a phone |
| Owner's follow-up: Start recording is yellow at night / black by day; ▶ on each dialogue plays its chosen takes; room tone starts with a Start button, no countdown, 15 s; Render and then Export sit at the bottom of the Arrangement step (3 steps) | Completed — not yet tested on a phone |
| Rendered scene: ▶ and ⬇ (save as WAV 24-bit) beside the scene's menu; Arrangement shows Export plus Render again when the render is up to date; dialogue ▶ follows timeline trims | Completed — not yet tested on a phone |
| Night mode in warm yellow (buttons, selections, playhead) instead of blue; each character has its own colour in its initials circle and timeline lane | Completed — not yet tested on a phone |
| Waveforms coloured by loudness (green quiet → yellow → orange → red/pink loud) everywhere; Edit Studio: hold a clip 1 s (vibrates) to select several, Join mixes the selected clips of one track into one clip (gaps silent, undo works) | Completed — not yet tested on a phone |
| Edit Studio clips show a dense mint-green peak waveform (owner's sample); the overview's view box and playhead are white at night | Completed — not yet tested on a phone |
| Android build on Actions (unit tests, signed release APK, lint) | Tested — run 52790473724 succeeded (unit tests, signed release APK, lint) |

## Security, backup, help and background recording (branch `feat/edit-studio`)
| Item | Status |
|---|---|
| Settings → About: privacy statement and LGPL notice for LAME; `docs/PRIVACY_POLICY.md`, `docs/PLAY_STORE_CHECKLIST.md` | Completed — not yet tested on a phone |
| Recorder never stays stuck after an unexpected error; GitHub Actions pinned to commit hashes | Completed |
| Backup & restore (Settings): every project, recording, picture and edit in one ZIP chosen by the user; restore is checked (own format only, no paths outside the app, free space) and swapped in at the next start, keeping the old data if anything fails | Completed — not yet tested on a phone |
| Help & guide (Settings): ten short topics in English and Bangla | Completed — not yet tested on a phone |
| Recording continues with the screen off or another app open: microphone foreground service with an ongoing notification and Stop; swiping the app away stops and saves the take | Completed — not yet tested on a phone |

## Next
Owner phone test of the Edit Studio (and the Project Studio). Then real-device fixes and release (step 8).

## Owner actions
1. Install the new APK and try: Start recording in a scene → stay silent for the 20 s room tone → record every
   speaker (watch the live meter) → listen on the timeline, compare noise removal Off / Medium → confirm → export.
2. Try the microphone test in a quiet and in a noisy place.
3. Report anything that looks wrong or confusing (screenshots help).
4. Try Settings → Backup & restore: make a backup, then restore it; and record a take with the screen turned off.
5. Before a Play Store release, follow `docs/PLAY_STORE_CHECKLIST.md`.
