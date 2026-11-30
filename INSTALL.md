# Installing LockTime on your Galaxy S23 (USB cable)

You need: the S23, a USB-C cable that carries data, and this Mac.
The app file is `LockTime.apk`. Download it from the [latest release](https://github.com/dosiceanu/LockApp/releases/latest) and put it in the folder where you run the commands below. You can also build it yourself (see the README).

## 1. Turn on USB debugging on the phone (one time)

1. **Settings → About phone → Software information**.
2. Tap **Build number** 7 times. Enter your phone PIN if asked. You'll see "Developer mode has been turned on".
3. Go back to **Settings**. Scroll to the bottom → **Developer options**.
4. Turn on **USB debugging**.

## 2. Connect and install

1. Plug the phone into the Mac.
2. On the phone, a popup asks **"Allow USB debugging?"** → tick *Always allow from this computer* → **Allow**.
   (If it doesn't appear, pull down the notification shade, tap the USB notification and pick **File transfer**.)
3. On the Mac, run these from this folder:

```bash
~/Library/Android/sdk/platform-tools/adb devices
```

It should list one device ending in `device`. If it says `unauthorized`, check the phone for the popup.

```bash
~/Library/Android/sdk/platform-tools/adb install -r LockTime.apk
```

It prints `Success`. LockTime is now in your app drawer.

## 3. First-run setup on the phone

Open **LockTime** and follow the steps:

1. **Create your PIN** (6 digits, entered twice). There is no recovery. If you forget it, you have to clear LockTime's data, which deletes your rules.
2. **Accessibility**: tap *Open Accessibility settings* → **Installed apps** → **LockTime** → turn on → **Allow**.
   - If Samsung says **"Restricted setting"**: open **Settings → Apps → LockTime → ⋮ (top right) → Allow restricted settings**, then try again.
3. **Notifications**: tap *Allow*. LockTime shows a silent "LockTime is active" notification so Android doesn't stop it.
4. **Battery**: tap *Allow running in background* → **Allow**. Then also do this Samsung step:
   **Settings → Battery → Background usage limits → Never sleeping apps → + → LockTime**.

Then tap **Lock an app**, pick an app, and set its limits.

## Good to know

- Limits reset every night at midnight.
- For apps without a time limit, coming back within 5 minutes continues the same opening (adjustable in LockTime's Settings, from 5 seconds to 60 minutes). For apps with a time limit, you have 30 seconds.
- To update LockTime later, run the same `adb install -r LockTime.apk` command. Your rules and PIN are kept.
- You can turn USB debugging off again after installing (Developer options → USB debugging).
