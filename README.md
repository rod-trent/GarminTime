# Garmin Time

Shows the Garmin battery on your Android phone, and the phone battery on your Garmin.

The watch can read its own battery. It cannot read the phone battery, so a small Android app sends that number through Garmin Connect. Connect IQ apps also cannot be both a watch app and a data field, so those are two installs that share one phone app.

## What you get

- **Android home screen widget** and app. The big number is the watch battery. The smaller number is the phone battery. A `+` means that battery is charging.
- **Phone Battery watch app.** Full screen phone battery, plus the watch battery underneath. On current watches it also appears in the glance list.
- **Phone battery complication.** The watch app publishes a public complication named "Phone battery". Add it on watch faces that accept Connect IQ complications, including Face It. Built-in Garmin faces that only list Garmin's own data fields will not show it.
- **Phone Battery data field.** Add it to an activity data page (run, bike, walk, and so on). The label is `Phone`. This is separate from the watch-face complication. Phone messages in a data field need Connect IQ 5.0, so older watches get the app and complication only.

## Requirements

- Garmin Connect installed, with the watch paired
- Connect IQ SDK (the build script uses the SDK selected in the SDK Manager)
- Android Studio, or a JDK 17 and the Android SDK
- Android 8 or newer

The phone app is Android-only. iOS can talk to Connect IQ, but a home-screen widget that stays updated in the background is a separate project.

## Build the watch apps

From the repo root:

```powershell
powershell -File scripts\update-products.ps1
powershell -File scripts\build-connectiq.ps1 -Device fenix7
```

`update-products.ps1` fills both manifests from the device catalog in the SDK. The watch app targets devices on API 4.2 or newer that can publish complications. The data field targets API 5.0 and up, including Edge bike computers. Edge does not support Connect IQ complications, so it gets the data field only.

The first build writes `connectiq/developer_key.der`. That key signs the apps. Keep the same key if you later upload to the Connect IQ store. It is gitignored.

Outputs:

- `connectiq/phone-battery/bin/phone-battery-<device>.prg`
- `connectiq/phone-battery-field/bin/phone-battery-field-<device>.prg`

Sideload both with the Connect IQ SDK (`monkeydo`) or copy them on with Garmin Express. In the simulator, the phone battery stays `---` until the Android app sends a message.

Open the watch app once after installing it. That registers a background update every five minutes, which is the shortest interval Connect IQ allows. The phone also sends its battery when the percentage changes, and again every 15 minutes. Each of those messages gets a watch-battery reply. The phone sends one message at a time and does not resend a reading the watch already has until the next 15 minute refresh. If the watch reading is more than 12 minutes old, the phone asks for a new one and waits longer between each unanswered request.

If the phone app says Garmin Connect stopped passing watch updates, force stop Garmin Connect in Android settings and open it again. Garmin Connect can stop delivering Connect IQ messages while it still shows the watch as connected, and Android does not let another app restart it.

If the watch is charging from a computer's USB port and shows only the charging screen, Connect IQ apps are paused. Updates resume after you unplug it. A wall charger normally keeps them running.

## Build the Android app

```powershell
cd android
gradle wrapper
.\gradlew.bat assembleDebug
```

Install `android/app/build/outputs/apk/debug/app-debug.apk`. `android/local.properties` points at the Android SDK and is gitignored.

On the phone:

1. Install Garmin Connect and pair the watch.
2. Open Garmin Time and allow the notification. The sync service has to stay running so Garmin Connect can deliver messages while the app is in the background.
3. Long-press the home screen, add the **Watch battery** widget.

Both Connect IQ apps have to be installed on the watch. The phone sends the phone battery to each app id. Only the watch app sends the watch battery back.
