# লিখো — Likho (Android)

**যেকোনো app-এ text select করুন, এক tap-এ grammar ঠিক, বাংলা–English অনুবাদ, rewrite।**

WhatsApp, Slack, Messenger — যেখানেই লিখুন, text select করলেই ছোট্ট একটা pill আসে: **লিখো | ⇄**। "লিখো" চাপলে panel খোলে, ⇄ চাপলে সরাসরি অনুবাদ হয়ে chat-এর লেখাটাই বদলে যায়। Copy-paste লাগে না।

- সম্পূর্ণ **free ও open source** (MIT License)
- নিজের **free Gemini API key** দিয়ে চলে — key শুধু আপনার phone-এই থাকে, কোথাও পাঠানো হয় না
- Android 8 বা তার বেশি

## Features

- **Grammar fix** — ভুল ঠিক করে, কোন শব্দ বদলালো highlight করে দেখায়
- **বাংলা → English** আর **English → বাংলা** অনুবাদ (দুটো দিকই)
- **এক tap-এ অনুবাদ-বদল (⇄)** — panel না খুলেই select করা লেখা অনুবাদ হয়ে জায়গাতেই বসে যায়
- **Rewrite** — Professional / Friendly / Concise / Formal tone-এ আবার লেখা
- **Replace** — chat-এর লেখা সরাসরি বদলে দেয়; অন্যের message select করলে Copy
- Pill আসে **শুধু text select করলে** — লেখার (typing-এর) সময় কখনো আসে না

## আগে যা লাগবে

**Free Gemini API key** — [aistudio.google.com](https://aistudio.google.com) → "Get API key" → key copy করুন।

## Install

1. GitHub Releases থেকে **likho.apk** download করুন
2. APK-তে tap করে install করুন (নিচের বাধাগুলো আসতে পারে — সমাধান দেওয়া আছে)
3. App খুলে **Gemini API key** paste করে Save করুন
4. **Accessibility On করুন:** Settings → Accessibility → Downloaded apps (বা Installed apps) → **লিখো** → On
5. WhatsApp-এ গিয়ে text select করে test করুন — pill আসবে

## Install-এর বাধা ও সমাধান (সবগুলোই আসতে পারে)

### ১. Play Protect install আটকে দিচ্ছে

Sideload করা Accessibility app-কে Play Protect আটকায়।

1. Play Store → profile ছবি → **Play Protect** → ⚙ Settings
2. **"Scan apps with Play Protect"** সাময়িকভাবে **Off** করুন
3. Likho install করুন
4. Install শেষে Play Protect আবার **On করে দিন** (ভুলবেন না!)

### ২. "App was denied access" / Restricted settings

Accessibility On করতে গেলে এই লেখা এলে:

1. Home screen-এ **লিখো icon-এ long-press** → **App info**
2. উপরে ডানদিকে **⋮ (তিন ডট)** → **"Allow restricted settings"**
3. এবার Settings → Accessibility → Downloaded apps → **লিখো** → On

### ৩. Redmi / Xiaomi (MIUI/HyperOS)-তে App info খুঁজে পাচ্ছেন না

Home screen-এ লিখো icon-এ **long-press** করুন → **App info** আসবে। ওখান থেকেই ⋮ → Allow restricted settings।

### ৪. Pill আসছে না / হঠাৎ উধাও

- Settings → Accessibility → লিখো **Off করে আবার On** করুন (MIUI মাঝে মাঝে service বন্ধ করে দেয়, বিশেষ করে update-এর পর)
- App info → **Autostart On** করুন
- App info → Battery → **"No restrictions"** বেছে দিন
- মনে রাখুন: pill আসে **শুধু text select করলে**, typing-এর সময় না। Password field-এ pill আসবে না — এটা ইচ্ছে করেই।

### ৫. অনুবাদ/grammar কাজ করে না

App-এ API key ঠিকমতো paste হয়েছে কিনা দেখুন। Free key-র দৈনিক quota শেষ হলে পরদিন আবার চলবে।

### ৬. Replace হচ্ছে না

নিজের লেখার box-এ select করলে Replace হবে। অন্যের message বা যেখানে লেখা যায় না, সেখানে Copy করে paste করুন।

## নিজে build করতে চাইলে

Gradle লাগে না। JDK 17 + Android SDK (platforms;android-34, build-tools;34.0.0) `./tools/sdk`-তে রেখে:

```
./build.sh
```

প্রথম build-এ নিজের debug keystore তৈরি হবে — সেটা নিজের কাছেই রাখুন, GitHub-এ তুলবেন না।

## Privacy

- API key শুধু আপনার phone-এ encrypted অবস্থায় থাকে
- Select করা text শুধু আপনার নিজের Gemini key দিয়ে Google-এ যায়, অন্য কোথাও না
- কোনো tracking, কোনো account নেই

## License

MIT — free ব্যবহার, বদল, share সব করা যাবে।

---

*Mac version আলাদা repo-তে: likho-mac*
