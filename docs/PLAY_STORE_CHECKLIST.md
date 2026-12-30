# Google Play release checklist (owner actions, all free except the US$25 registration)

Done in the code:
- [x] No INTERNET permission, no ads, no analytics; microphone asked for only in context.
- [x] Cloud backup and device transfer excluded (recordings are personal).
- [x] Privacy statement inside the app (Settings → About) and `docs/PRIVACY_POLICY.md`.
- [x] LGPL notice for LAME inside the app (Settings → About) and in `THIRD_PARTY_NOTICES.md`; LAME is a separate shared library.
- [x] Recorder never stays stuck after an unexpected error; it reports the problem instead.
- [x] GitHub Actions pinned to exact commits.
- [x] Backup & restore inside the app (Settings), so users do not lose their work.
- [x] Background recording only inside a visible microphone foreground service with Stop.

Owner actions before release:
1. **Privacy policy URL** (required for microphone apps): publish `docs/PRIVACY_POLICY.md` free, e.g. as a public GitHub Gist or GitHub Pages, and paste the link in Play Console.
2. **Keystore safety:** keep two offline copies of the keystore file and its password (e.g. USB stick + Google Drive). Losing them means no more updates. Turn on **Play App Signing** in Play Console.
3. **Closed test:** new personal developer accounts must run a closed test with at least 12 testers for 14 days before production.
4. **Data safety form:** answer "No data collected" and "No data shared" (true for this app).
5. **Content rating questionnaire** and **target audience** (not for children).
6. **Device scope:** publish for phones only (the app is portrait, phone-only by design).
7. **Foreground service declaration:** in Play Console (App content → Foreground service permissions) declare the
   *microphone* type: "keeps a voice take recording when the user turns off the screen; the user starts and stops it,
   and a notification with Stop is always shown". Play may ask for a short screen video of this.
8. **Name check:** search Google Play for "VoiceNest" before publishing to avoid a name clash.
