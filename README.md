# Frost Mobile

A Frost launcher for Android: the look of the [Frost](https://github.com/ganeshak11/frost) desktop
(dark glass, Frost red `#F21D43`, Rufscript and JetBrains Mono, dark only) on a phone. With Frost
Link, the phone and the Frost laptop work as one machine.

Built for and tested on an Infinix GT 20 Pro (Android 16, XOS), with no root.

| Frost widgets | Home | Apps | Spotlight |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/widgets.png" width="200"> | <img src="docs/screenshots/home.png" width="200"> | <img src="docs/screenshots/apps.png" width="200"> | <img src="docs/screenshots/spotlight.png" width="200"> |

## Pages

- **Desk** (the default home): a 2×2 clock, an at-a-glance line (next event, rain or the weather
  now), Google search, your Android widgets, and a dock of four apps (phone, messages, Chrome,
  camera).
- **Frost widgets** (swipe right): Chronos, Music (artwork glow, beat bars, seek, controls), Laptop,
  Fortis Observe (today's portfolio traffic, once its token is set in Frost settings), Weather,
  Screen Time (phone and laptop together) and Calendar.
- **Apps** (swipe left): every app as a list with a `* # A–Z` strip; drag it to glide to a letter
  while the other letters' apps blur. Hold an app for its shortcuts, App info, Play Store, Uninstall.
- **Spotlight** (swipe up): apps, contacts, settings pages, calculator (`= 1250 * 1.18`), units and
  currencies (`10 km in miles`, `100 usd in inr`), files, web shortcuts (`gg:` `dd:` `yt:` `wp:`
  `mp:` `ps:`), your GitHub repos (`gh:`) and `> command`. Hold a result for its preview and actions.

## Everywhere

- **Frost Notes** over any app: tap or swipe the thin red strip at the top-right edge. Same notes as
  the laptop (one `.md` per note), Markdown styled as you type, a rendered preview, saved as you
  type. Never shown on the lock screen.
- **Quick settings tiles**: Frost Notes, Spotlight and Lock screen (add them in Frost settings).
- **Gestures** on empty space: double-tap to lock, hold for the home menu (widgets, notes,
  wallpaper, settings), swipe down for the notification panel. Wallpaper parallax across the pages.
- **Frost icons**: each app's own symbol in Frost red on a glass tile, made on the phone from the
  app's themed icon or its normal one. Original icons in Frost settings.

## Frost Link

Talks to `frost-link` on the laptop (`extras/link` in the Frost repo) over Tailscale, every three
minutes while the screen is on and whenever Frost opens. Nothing is sent anywhere else.

- **Notes** both ways; a note changed on both sides keeps both copies.
- **Screen time**: the phone's per-app time (from Android's usage stats; app names and seconds
  only) goes to the laptop; both devices show the same combined card.
- **Calendar**: the phone's events show in the laptop's Agenda card; the laptop's own events and
  feeds go into a local "Laptop (Frost)" calendar on the phone, which is never uploaded to Google.
- **Status**: battery and music both ways; play, pause and skip the laptop's music from the phone.

The laptop's address is set in Frost settings → Laptop link (`100.x.y.z:47830`).

## Build and install

Needs the Android SDK (compileSdk 37.2), a JDK (the project points Gradle at Android Studio's
bundled one in `gradle.properties`; change `org.gradle.java.home` for yours) and a phone with USB
debugging.

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package compile -m speed-profile -f org.frost.launcher
```

**After a fresh install (or clearing Frost's data), run this once.** It lets Frost switch its
accessibility service on only while it locks the screen. Without it the service would have to stay
on all the time, and UPI and banking apps (GPay, PhonePe, BHIM, Paytm) refuse to pay while any
accessibility service is on:

```bash
adb shell pm grant org.frost.launcher android.permission.WRITE_SECURE_SETTINGS
```

The release build is signed with the debug key and minified. Then choose Frost as the home app.

## Permissions

Each one is asked for on the phone, and every feature works without the others.

| Permission | For |
|---|---|
| Calendar (read, write) | Calendar card, at-a-glance line; the local "Laptop (Frost)" calendar |
| Contacts, photos and media | Spotlight results |
| Microphone | the Music card's beat bars (the audio output only, while the page is on screen) |
| Notification access | the Music card and notification dots |
| Usage access | screen time |
| Accessibility ("Frost: lock screen") | double-tap to lock and the Lock tile; Frost switches it on only while locking, so UPI and banking apps keep working. Reads nothing on screen |
| Write secure settings (once, over adb: `adb shell pm grant org.frost.launcher android.permission.WRITE_SECURE_SETTINGS`) | lets Frost switch that service on and off by itself |
| Display over other apps | the Frost Notes strip and panel |

## Fonts

Rufscript and JetBrains Mono are bundled under the SIL Open Font License.
