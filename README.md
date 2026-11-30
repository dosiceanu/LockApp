# LockTime

An Android app that helps you use certain apps less. For each app you choose:

- **Openings per day**: how many times you can open it.
- **Time per opening**: how long each visit can last, or no limit.
- **Night lock**: a time window (e.g. 22:00–07:00) when it's locked no matter what.
- **Block message**: pick one or write your own (max 255 characters).

All limits reset at midnight. A single 6-digit PIN (plus an "are you sure?" step) is the only way past a block, and a PIN unlock is good for one visit. Loosening a limit or removing an app also needs the PIN. Everything is stored on the phone; the app has no internet permission.

## How it works

- An **Accessibility Service** is told by Android whenever a different app comes to the front. It only uses app names, never screen content. It is event-driven (no polling), so battery use is negligible.
- A small, pure rule engine (`app/src/main/java/com/locktime/logic/RuleEngine.kt`) decides whether to allow or block.
- Blocking shows a full-screen LockTime screen over the app.
- A silent foreground notification keeps the service alive on phones that put background apps to sleep (e.g. Samsung).

"What counts as an opening": coming back to an app within a short gap (5 seconds to 60 minutes, set in LockTime's Settings) continues the same opening. For apps with a time limit, you have 30 seconds.

## Build

Requirements: JDK 17 and the Android SDK (platform 36).

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It's signed with the local debug key, which is fine for sideloading onto your own phone.

## Install

See [INSTALL.md](INSTALL.md) for step-by-step USB installation and first-run setup, including the Samsung-specific settings.

## Project layout

```
app/src/main/java/com/locktime/
  data/      rules, daily state, PIN (salted PBKDF2), storage
  logic/     RuleEngine: openings, sessions, lock windows, midnight reset
  service/   LockService: the accessibility service that applies the rules
  ui/        Compose screens: setup, home, app picker, rule editor, settings, block screen
docs/superpowers/   design spec and implementation plan
```

## License

GPL-3.0. See [LICENSE](LICENSE).
