# DongDongUnlock

[简体中文](README.md) | English

![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
[![Release](https://img.shields.io/github/v/release/yyrocg-afk/DongDongUnlock)](https://github.com/yyrocg-afk/DongDongUnlock/releases)
[![Based on TriplePressUnlock](https://img.shields.io/badge/based%20on-TriplePressUnlock-blue)](https://github.com/ikanam/TriplePressUnlock)

A small utility for Android retro handhelds.

It started as a fork of [TriplePressUnlock](https://github.com/ikanam/TriplePressUnlock) for triple-press unlock, then more and more things got piled on: cover and video carousels on the lock screen, color themes, corner widgets. These days the main use isn't really locking the screen anymore. It's picking up your handheld when you have a spare moment, looking through the game covers and videos you've collected over time, then putting it back in the drawer to gather dust. Most of us don't have time to actually play games anymore; tinkering with media libraries is fun enough on its own.

If all you want is a plain triple-press unlock, just use the original [TriplePressUnlock](https://github.com/ikanam/TriplePressUnlock) — it's leaner and does exactly that.

This is not a password lock. It doesn't encrypt data and can't replace a PIN or pattern lock. The app has no network access, doesn't read other apps' screen content, and keeps all settings on the device.

## Lock-screen carousel demo

![Lock-screen media carousel demo with the open-source homebrew games MORDOBOY GBA, Super Tilt Bro. and Miniplanets](docs/media/carousel-demo.gif)

> Game footage in the demo comes from the open-source homebrew games **MORDOBOY GBA**, **Super Tilt Bro.** and **Miniplanets**; see [CREDITS](CREDITS) for attribution and licenses. [MP4 version](docs/media/carousel-demo.mp4).

## Screenshots

| Lock screen | Lock settings |
| --- | --- |
| <img src="docs/screenshots/lock.png" width="100%"> | <img src="docs/screenshots/appearance-en.png" width="100%"> |
| **Media library** | **Corner widgets** |
| <img src="docs/screenshots/media-en.png" width="100%"> | <img src="docs/screenshots/corners.png" width="100%"> |

## How it works

- When the screen wakes, a lock layer covers it and shows the time, battery, hint text and three unlock dots. With the media carousel enabled, it plays a random game cover or video; the four corners can show the game title, logo, 3D box art, or cartridge art.
- Unlock by pressing the same controller button (or key) three times: A/B/X/Y, D-pad, L1/R1/L2/R2, Start/Select all work. Or swipe across the screen with one finger.
- Left alone, it turns the screen off after a while. The timeout is adjustable.
- After unlocking you're back on the launcher or in your running game, and button presses pass through again. The lock returns the next time the screen wakes.
- Volume keys keep working while locked.

## Requirements

- Android 8.0 (API 26) or newer.
- An Android handheld with physical controls, or a touchscreen device (swipe to unlock).
- For the media carousel: an existing ES-DE or TianmaG media library on the device.

## Install

Download the latest `DongDongUnlock-<version>.apk` from [Releases](https://github.com/yyrocg-afk/DongDongUnlock/releases) — currently 2.0.3. Allow "install unknown apps" when your browser or file manager asks.

Or with adb:

```sh
adb install DongDongUnlock-2.0.3.apk
```

Upgrading from 2.0.2 / 2.0.1 / 2.0.0 / 1.9.9 or another official release can be done in place (same release signing key) and keeps your settings; older test builds or differently signed builds must be uninstalled first. The APK doesn't include any cover or video assets; those come from your own media library.

## First run

The app opens with a six-step first-start guide. Just follow along and skip steps you don't need. The important ones:

1. **Enable the accessibility service**: find "DongDong Unlock Service" in system settings and turn it on. On Android 13 and newer, if the switch is greyed out, go to the app info page, open the top-right menu, and tap "Allow restricted settings" first.
2. **Set the system screen lock to "None"**: Settings → Security → Screen lock → None. The "Advanced → System lock settings" entry in the app jumps straight there. Otherwise the system lock screen shows up first when the screen wakes.
3. **Allow background running**: allow it under "Advanced → Battery optimization", then also give the app a pass in the system battery and autostart managers. If the service gets killed, button unlock stops working.
4. **Media permission and folders** (optional): allow "All files access". The ES-DE default is `Internal storage/ES-DE/downloaded_media`, and TianmaG is `Internal storage/Roms`. If yours live elsewhere, pick the folder manually in the guide.
5. **Gamepad button self-check**: press each button as prompted to record the real key codes on this device. Skip keys your pad doesn't have.
6. **Tap "Test lock" at the bottom left**: press the same button three times or swipe; if it returns to the launcher, you're done.

To run the guide again: "Advanced → Gamepad → Run the first-start guide again".

## Settings

Four tabs. The gamepad works here too: A confirms, B goes back, L1/R1 switch tabs, L2/R2 move between cards.

- **Lock**: preview, background color or image, time and battery display, 24-hour clock, idle screen-off timeout, icon and text size/color/opacity, unlock dot shape and color.
- **Media**: media carousel toggle, ES-DE and TianmaG folders, scan, scan at startup, platform filter, play images or videos, favourite button, corner items, dwell time, delay, fade in/out, keep screen on, auto screen-off, blurred background, video aspect ratio, volume, quiet hours.
- **Behavior**: transition animation on/off and speed (standard/slow), tiered button vibration.
- **Advanced**: theme, language, shortcuts to accessibility / background running / system lock settings, diagnostic log, backup & diagnostics, experimental (triple START game launch — experimental), gamepad button detection and A/B swap, rerun guide, about and privacy.

## Media carousel

Reads the ES-DE or TianmaG media library on the device and randomly plays covers and videos on the lock screen.

- Default folders: `Internal storage/ES-DE/downloaded_media` and `Internal storage/Roms` (TianmaG arcade games live under `Roms/Arcade/<group>/media`).
- Pick the folder on the Media tab and scan once, then turn the carousel on. You can use only one library, or filter by platform.
- When ES-DE's `gamelist.xml` provides a Chinese game title, it is preferred for display.
- Media assets belong to their respective rights holders. This project doesn't bundle or distribute them.
- README demo GIF and images use open-source homebrew game footage (see [Demo assets](#demo-assets)); it is not bundled with the APK.

## Demo assets

Demo and feature showcase material in this project (README images, animated previews and feature demos: `docs/media/carousel-demo.gif` / `.mp4`, `docs/screenshots/lock.png`, etc.) uses the following open-source homebrew games. Footage is captured on the device lock screen and then cropped, scaled or assembled, solely to demonstrate this app's features, with no affiliation or endorsement by the original authors. The games themselves are not distributed with this project:

- **MORDOBOY GBA** (GBA, arcade fighter) — © 2026 lipucka; code MIT License, art / music / sound CC BY 4.0; [Codeberg](https://codeberg.org/lipucka/MORDOBOY-GBA) (v1.05)
- **Super Tilt Bro.** (NES, platform fighter) — © sgadrat; WTFPL v2; [GitHub](https://github.com/sgadrat/super-tilt-bro) (v2.6)
- **Miniplanets** (Genesis / Mega Drive, 3D mini-planet platformer) — © 2016, 2022 Javier Degirolmo (Sik); zlib License; [GitHub](https://github.com/sikthehedgehog/miniplanets) (REMIX REV04)

See [CREDITS](CREDITS) and `docs/licenses/` for full attribution, license texts and modification notes.

## Game launch (experimental)

A new **experimental / test** feature in 2.0.0, on by default. Turn it off under "Advanced → Experimental → Triple START launches game".

- It only tries to launch a game when the lock screen carousel is **showing a launchable game frame** and the button used for this triple press is **START** (currently aimed at GBA frames indexed through ES-DE, launched via RetroArch).
- Other buttons still unlock to the desktop as usual; pressing START on a non-launchable frame just unlocks normally.
- A failed launch never blocks unlocking or the lock screen; the app shows a hint and returns to the desktop/lock screen.
- Verification is limited: treat it as an experimental preview. It is not guaranteed to work on every device or game; reports about devices and games are welcome via GitHub Issues.

## Backup & diagnostics

"Advanced → Backup & diagnostics" can export or restore a zip backup. Besides appearance, behavior and media settings, backups from 2.0.0 also include first-start guide completion, gamepad button mapping, language, theme, the diagnostic log switch and media favourites. Importing an older backup leaves any missing fields unchanged. Backup files stay where you save them and are never uploaded.

## Easter egg

There's a small easter egg hidden in the lock screen. Try pressing around some idle afternoon.

## FAQ

**Pressing three times doesn't do anything?**

1. Check whether "DongDong Unlock Service" is still enabled.
2. Check whether the app got killed in the background.
3. Go to "Advanced → Gamepad → Re-detect pad buttons" to check the key codes, then tap "Test lock".
4. Try swiping with one finger.
5. On Android 13+, check that "Allow restricted settings" is enabled.

**It stopped locking one day?**

Usually the accessibility service was turned off by the system, or the app was cleared in the background. Re-enable the accessibility service and add the app to the battery/background allowlist.

**Does it drain the battery?**

Not noticeably. It only handles a little logic on screen-on, screen-off, button, and touch events. No polling, no networking, no wake locks. Actual drain still depends on the handheld's background policy.

**Does it connect to the network or upload data?**

No. The app doesn't request network permission. Settings, appearance and the media index stay on the device. To move to a new device or reset, export a backup from "Advanced → Backup & diagnostics".

**How do I get back to normal operation if something goes wrong?**

Turn off "DongDong Unlock Service" in system accessibility settings. If the UI is misbehaving and you can't reach settings, clear enabled accessibility services over ADB (this also disables other accessibility apps):

```sh
adb shell settings put secure enabled_accessibility_services null
```

## Build from source

Requires JDK 17 and Android SDK 36:

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

For a release build, provide signing details in `local.properties` or environment variables:

```text
RELEASE_STORE_FILE
RELEASE_STORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
```

Then run `./gradlew assembleRelease`.

## Thanks

Thanks to Moo_ningning for their support.

Thanks to Bilibili creator dobzpoq for the open-source Kpa series (KpaHome, Kpalock, Kpalog, KpaShots, KpaCapture), which provided reference and inspiration for DongDongUnlock's anti-flash and timing hardening.

Thanks to coconomo for hardware support and contributions.

Thanks to the authors of the open-source homebrew games MORDOBOY GBA, Super Tilt Bro. and Miniplanets.

## License and third-party

- This project is a derivative work of [TriplePressUnlock by jarman (ikanam)](https://github.com/ikanam/TriplePressUnlock); the core implementation comes from the original author. The upstream project had no LICENSE file when it was published, so this project is distributed with attribution and source credit. See [CREDITS](CREDITS) and [NOTICE](NOTICE).
- Runtime dependencies: AndroidX Media3 (`androidx.media3:media3-exoplayer`, Apache License 2.0), Jetpack Compose and other AndroidX components. Everything else is Android framework API.
- Game covers, videos and other media assets belong to their respective rights holders. This project doesn't bundle them; please provide your own legit ES-DE / TianmaG media library.
- Attribution, license texts and modification notes for the open-source homebrew game assets used in README demo GIF, images and the lock-screen demo screenshot are listed in [CREDITS](CREDITS) and under `docs/licenses/`.
