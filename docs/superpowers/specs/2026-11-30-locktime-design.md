# LockTime — Design

Date: 2026-11-30 · Target device: Samsung Galaxy S23 (One UI, Android 14+), Android only.

## Intent

The owner wants to use certain apps less. LockTime limits how often and how long
chosen apps can be opened each day, and blocks them entirely during a nightly
window. A blocked app shows a message the owner wrote for it. A single 6-digit
PIN plus an "are you sure?" step is the only way past a block.

## Goals

- Pick any installed launchable app and attach a rule to it; different rules per app.
- Per-app rule:
  - **Openings per day** (e.g. 3).
  - **Session time** in minutes; `0` = unlimited (only the openings count matters).
  - **Lock window** (optional): a start time (e.g. 22:00) and an end time
    (e.g. 07:00). Inside the window the app is blocked no matter what the counter says.
    The window may cross midnight.
  - **Block message**: chosen from a predefined list or custom, max 255 characters.
- Counters for all apps reset at **local midnight**, always. Counting starts in the
  current day the moment a rule is created (a rule created at 22:00 resets at 00:00).
- Runs permanently in the background, including after the LockTime UI is closed and
  after a phone reboot, with minimal battery use.
- Everything stored locally on the phone. No network permission.
- A clean, intuitive UI where everything can be set up right away.

## Non-goals

- iOS, tablets-specific layouts, multiple users/profiles.
- Cloud sync, accounts, analytics, statistics/history screens.
- Preventing the owner from disabling LockTime's Accessibility Service or
  uninstalling it via Android Settings (would require device-admin style lock-down;
  out of scope).
- Unit tests (owner explicitly asked for none). Testing is manual on an emulator.
- Extra features not asked for (warnings before a session ends, streaks, schedules
  per weekday, etc.).

## Anti-goals

- Noticeable battery drain (no polling loops, no wake locks, no periodic alarms
  beyond the midnight reset).
- Blocked app visible/usable for a noticeable moment before the block appears.
- A trivial bypass inside LockTime itself (loosening rules without the PIN).

## Approaches considered

1. **Native Kotlin + AccessibilityService (chosen).** The service receives
   `TYPE_WINDOW_STATE_CHANGED` events when any app comes to the front and reacts
   instantly. Event-driven, near-zero battery, small APK, one language. Cost: the owner
   must enable the service once in Settings → Accessibility (Samsung shows a warning).
2. Kotlin + UsageStats polling from a foreground service. No Accessibility permission,
   but a ~1s polling loop costs battery and the blocked app flashes before the block.
   Rejected: conflicts with "lightweight".
3. Flutter UI + Kotlin service. Bigger APK (~20 MB), two languages, the blocking core
   is Kotlin anyway. Rejected: no benefit for an Android-only app.

## Decided behaviour (as agreed with the owner)

### What counts as an opening

LockTime can only see "app came to the front" and "app left the front"; it cannot see
whether an app was really closed.

- **Session time = 0 (unlimited):** an opening is counted when the app comes to the
  front and the owner has been away from it for **more than the gap** (default 5
  minutes, adjustable in LockTime settings, applies to all apps). Leaving and coming
  back within the gap is the same opening.
- **Session time > 0:** leaving the app ends the session and the next return counts a
  new opening ("losing focus counts") — **except short trips**: coming back within
  **30 seconds** continues the same session (owner's decision). The session timer runs
  only while the app is in front and pauses while away. When it reaches the limit, the
  block screen appears.
- **Screen off / lock:** turning the screen off counts as being away (timer paused);
  the normal gap (session 0) or 30 s grace (session > 0) decides whether returning is a
  new opening. Measured from screen-off. Needs a `SCREEN_OFF`/`USER_PRESENT` receiver
  registered from the service. *(builder's call, consistent with the above)*
- **Split-screen / pop-up / PiP:** treated by what Android reports as the front window
  (`typeWindowStateChanged`); no special handling. *(builder's call; accepted
  imprecision)*
- The first entry in a day always counts as an opening.

### When an app is blocked

On the app coming to the front, LockTime blocks it if any of:
1. Current time is inside its lock window.
2. Openings used today ≥ openings allowed (and this entry would be a new opening).
3. (Session time > 0) the running session reaches its limit → block shown mid-use.
4. Inside an open, allowed session, the lock window starts → block shown mid-use.

Openings that are within the gap (session time 0) and therefore not new openings are
not blocked by rule 2, so the last allowed opening can be continued after a quick switch.

### Block screen

Full-screen LockTime screen over the blocked app showing: app icon and name, the
owner's message for that app, the reason (e.g. "3 of 3 openings used today",
"Session time over", "Locked 22:00–07:00"), and two buttons:
- **Close** → sends the user to the home screen.
- **Unlock with PIN** → PIN entry → "Are you sure you want to open <app>?" (Yes / No).
  Yes returns to the app for **one session**: usable until the owner leaves it (or, if a
  session time is set, until that time runs out), then blocked again. Nothing is reset;
  the counter stays as it was.
  *Builder's calls:* the PIN-unlocked session is **not** added to today's count. "Leaving"
  it uses the same rule as normal use (gap for session 0, 30 s grace for session > 0),
  so a quick switch does not re-block. If session time > 0, the unlocked session gets a
  fresh full session time. Unlocking works the same inside the lock window.

### PIN

- One 6-digit PIN for all of LockTime, created during first-launch setup (entered
  twice to confirm).
- Required for: unlocking a blocked app, loosening a rule (more openings, longer or
  unlimited session, shorter/removed lock window), removing an app, changing the PIN.
- Not required for: adding a new app, making a rule stricter, editing the message.
- *Builder's calls:* increasing the global opening gap needs the PIN (decreasing does
  not). Changing a lock window needs the PIN if any minute that was locked would become
  unlocked. After 5 wrong PIN attempts, entry is disabled for 30 seconds. No PIN
  recovery: forgetting it means clearing LockTime's data / reinstalling.

### Predefined messages (builder may tweak wording)

- "You've had enough of this app today."
- "Is this really how you want to spend your time?"
- "Go do something you'll be proud of."
- "Put the phone down. Breathe."
- "Tomorrow is a new day."

## UI (Jetpack Compose, Material 3, follows system light/dark)

1. **First-launch setup:** welcome → create PIN → grant Accessibility (button opens the
   right Settings page, with short instructions) → allow notifications → disable battery
   optimisation / Samsung "sleeping apps" (button + instructions) → done.
2. **Home:** list of locked apps as cards (icon, name, today's "2 of 3 openings",
   session time, lock window, status chip: Available / Blocked). A warning banner
   appears if the Accessibility Service is off. Floating "+" button to add an app.
3. **App picker:** searchable list of installed launchable apps (excluding LockTime and
   the launcher).
4. **Rule editor:** openings (stepper), session minutes (stepper, 0 = unlimited),
   lock window toggle + two time pickers, message (choose predefined or write custom with
   live 0/255 counter). Save / Remove.
5. **Settings:** change PIN, opening gap minutes, permission status shortcuts.

## Technical constraints / architecture

- Language Kotlin, UI Jetpack Compose, minSdk 26, targetSdk latest stable (35+).
- `AccessibilityService` listening only to `typeWindowStateChanged`, package names
  only, no content reading (`canRetrieveWindowContent=false`). It ignores system UI,
  the launcher, the keyboard and LockTime itself.
- Session timer and lock-window start during use: a single `Handler.postDelayed`
  scheduled for the exact moment, cancelled when the app leaves the front. No loops.
- Persistent: the Accessibility Service is kept alive by Android while enabled and
  restarts after reboot automatically. Because an emulator can't reproduce One UI's
  background killing, the service also promotes itself to a foreground service with a
  silent, low-priority "LockTime is active" notification from the start *(builder's
  call)*, plus the battery-optimisation / sleeping-apps exemption in setup.
- Midnight reset: computed lazily — each counter stores the date it belongs to; on
  read, a counter from a previous day counts as 0. No alarm needed.
- Storage: local only (SharedPreferences/DataStore with JSON, or Room — builder's call;
  keep it light). PIN stored as a salted hash, never plaintext.
- No INTERNET permission.

## Left to the builder

- Exact storage library, package structure, visual polish, icon, colours.
- Exact wording of instructions and reasons.
- Testing approach: manual testing on an Android emulator via adb, by a subagent.
