# Third-party notices

| Component | Licence | Use |
|---|---|---|
| AndroidX (Core, AppCompat, Activity, Lifecycle, Navigation, DataStore, SplashScreen) | Apache License 2.0 | App framework |
| AndroidX Room | Apache License 2.0 | Project database |
| Kotlin Symbol Processing (KSP) | Apache License 2.0 | Build-time code generation for Room (not shipped in the app) |
| Jetpack Compose and Material 3 | Apache License 2.0 | User interface |
| Kotlin standard library and coroutines | Apache License 2.0 | Language runtime |
| Gradle wrapper | Apache License 2.0 | Build tool (not shipped in the app) |
| LAME 3.100 (libmp3lame, vendored source in `app/src/main/cpp/lame`) | GNU LGPL 2.0 or later | MP3 export. Built as its own shared library `libmp3lame.so` so it can be replaced; source and licence ship in this repository |
| Freeverb algorithm (Jezar at Dreampoint) | Public domain | Reverb design, re-implemented in Kotlin |
| JUnit 4 | Eclipse Public License 1.0 | Tests only (not shipped in the app) |

Icons are drawn in the app's own code. No third-party audio, fonts or images are bundled.
All other DSP (noise reduction, EQ, dynamics, pitch/time, FLAC encoder, loudness meter) is the app's own Kotlin code.
AAC and Opus use the phone's built-in Android encoders.

## LGPL obligations for LAME
LAME 3.100 is used unmodified apart from the build configuration (`config.h`) and is linked dynamically as
`libmp3lame.so`, so users may replace it. The app shows this notice in Settings → About. The LAME source code is
available free at https://lame.sourceforge.io and in this repository under `app/src/main/cpp/lame`.

