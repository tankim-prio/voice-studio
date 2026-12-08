# Build আর ইনস্টল — সহজ নির্দেশিকা

Android Studio লাগবে না। GitHub নিজেই ক্লাউডে অ্যাপ (APK) বানিয়ে দেয়।

## ১. Build কীভাবে শুরু হয়
`main` branch-এ অ্যাপের code বদলালে build নিজে থেকেই শুরু হয়। নিজে শুরু করতে চাইলে:
1. Repository খুলুন: https://github.com/tankim-prio/voice-studio
2. উপরে **Actions** ট্যাবে চাপুন।
3. বাঁ দিকে **Android build** চাপুন।
4. ডান দিকে **Run workflow** → branch `main` রেখে সবুজ **Run workflow** বাটনে চাপুন।

## ২. APK ডাউনলোড
1. **Actions** ট্যাবে সবচেয়ে নতুন **সবুজ টিক ✅** দেওয়া run-এ চাপুন।
   (লাল ❌ মানে build ব্যর্থ — ডাউনলোড করার কিছু নেই; Claude ঠিক করে দেবে।)
2. নিচে **Artifacts** অংশে যান।
3. **voice-studio-apk**-এ চাপুন — একটা `.zip` ফাইল নামবে।
   signing key এখনো বসানো না থাকলে নাম হবে **voice-studio-debug-apk** (৬ নম্বর অংশ দেখুন)।
4. zip খুললে ভেতরে `.apk` ফাইল পাবেন।

Artifacts ৭ দিন রাখা হয় (ফ্রি স্টোরেজ বাঁচাতে)। চাইলে যেকোনো সময় নতুন build চালানো যায়।

## ৩. ফোনে APK নেওয়া
যেকোনো একটা উপায়:
- **সরাসরি ফোনে:** ফোনের browser-এ GitHub-এ লগইন করে ২ নম্বর ধাপগুলো করুন, তারপর Files অ্যাপে zip খুলুন।
- **PC থেকে:** USB দিয়ে ফোন লাগিয়ে **File transfer** বেছে `.apk` ফাইলটা ফোনের **Download** ফোল্ডারে কপি করুন।
- **Google Drive:** নিজের Drive-এ আপলোড করে ফোন থেকে খুলুন।

## ৪. ইনস্টল
1. ফোনে **Files** → **Downloads** → `.apk` ফাইলে চাপুন।
2. Android বলবে এই অ্যাপ থেকে ইনস্টল বন্ধ আছে। **Settings** চাপুন → শুধু ওই একটা অ্যাপের জন্য
   **Allow from this source** চালু করুন → পেছনে আসুন।
3. **Install** চাপুন। Google Play Protect সতর্ক করলে **More details → Install anyway** চাপুন।
   এটা আপনার নিজের অ্যাপ, Play Store থেকে না আসায় এই সতর্কবার্তা দেখায়।
4. ইনস্টলের পর **Allow from this source** আবার বন্ধ করে দিতে পারেন।

Voice Studio আর আপনার Vokal TTS আলাদা অ্যাপ, ফোনে পাশাপাশি থাকবে; একটা আরেকটাকে মুছবে না।

## ৫. আপডেট
**voice-studio-apk** থেকে প্রতিটা APK একই স্থায়ী key দিয়ে সাইন করা আর ভার্সন নম্বর বড় হয়। তাই নতুন APK
পুরোনোটার ওপরেই ইনস্টল করবেন: ফাইলে চাপুন → **Update**। আপনার ডেটা থেকে যাবে, uninstall লাগবে না।

একবারের নোট: key বসানোর আগের **debug** অ্যাপটা আলাদা অ্যাপ হিসেবে পাশে থাকবে।
দরকার না থাকলে ওটার আইকন চেপে ধরে **Uninstall** করুন।

## ৬. স্থায়ী signing key বসানো (একবার, প্রায় ৩ মিনিট)
Claude আপনাকে দুটো মান আলাদা ফাইলে দেবে: **VS_KEYSTORE_BASE64** (লম্বা লেখা) আর **VS_KEYSTORE_PASSWORD**।
লম্বা লেখা কপি করতে PC-র browser সহজ।
1. খুলুন: https://github.com/tankim-prio/voice-studio/settings/secrets/actions
2. সবুজ **New repository secret** চাপুন।
3. Name: `VS_KEYSTORE_BASE64` — Secret: লম্বা লেখাটা হুবহু পেস্ট করুন — **Add secret**।
4. আবার **New repository secret** চাপুন।
5. Name: `VS_KEYSTORE_PASSWORD` — Secret: পাসওয়ার্ড পেস্ট করুন — **Add secret**।
6. Claude-কে জানান "secrets দিয়েছি"। পরের build থেকে **voice-studio-apk** পাবেন।

Key ফাইল আর পাসওয়ার্ড নিজের গোপন জায়গায় (যেমন নিজের Google Drive) রেখে দিন — repository-তে কখনো না,
কাউকে না। এই key হারালে কোনো নতুন ভার্সন আর আগের অ্যাপের ওপর আপডেট হবে না (Play Store-এও না)।
GitHub secret এনক্রিপ্ট করে রাখে, পরে আপনাকেও আর দেখায় না।

## ৭. কোনো সমস্যা?
Claude-কে পাঠান: ফোনের মডেল, Android ভার্সন, কী চেপেছিলেন আর কী হলো (screenshot দিলেও হবে)।
ভয়েস রেকর্ডিং পাঠানোর দরকার নেই।

## Technical details
- Workflow: `.github/workflows/android-build.yml` — runner `ubuntu-latest`, JDK 17, validated Gradle wrapper.
- Commands: `./gradlew :core:domain:test testDebugUnitTest assembleRelease lintDebug`
- Release AAB for Google Play: planned before any public release, signed with the same key as the upload key.
