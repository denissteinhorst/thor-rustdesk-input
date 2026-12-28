<div align="center">

[![Latest release](https://img.shields.io/github/v/release/denissteinhorst/thor-rustdesk-input)](https://github.com/denissteinhorst/thor-rustdesk-input/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE)
![Platform](https://img.shields.io/badge/platform-AYN%20Thor-444)

</div>

# Thor RustDesk Input

> [!NOTE]
> **Run RustDesk on the top screen of your AYN Thor and use the bottom screen as a touchpad and keyboard.** Use the Android keyboard you already have, open a number pad, or bring up keys such as Ctrl, Alt, Tab and the arrows.
>
> [Download the APK][apk] · [Latest release][release]

## Install and use

1. Download and open [`thor-rustdesk-input.apk`][apk] on your Thor. If Android asks, allow APK installation for the app that opened the file.
2. Open [RustDesk](https://rustdesk.com/) on the **top screen** and connect to your computer.
3. Launch **Thor RustDesk Input** to open the touchpad on the **bottom screen**. Allow **Display over other apps** if Android asks.
4. Tap **Tastatur** or **Numpad** to type, **⚙** for settings, or **×** to close the panel. Match the remote keyboard layout to your computer in settings (German QWERTZ or US English QWERTY).

## Touchpad and keyboard

- **Move and click:** one finger moves the pointer. Tap with one, two or three fingers to left-, right- or middle-click, or use the mouse buttons beneath the pad. Double-tap and drag to hold the left button.
- **Scroll, zoom and pan:** two fingers scroll, pinching zooms the RustDesk canvas, and three fingers move the canvas. You can swap the two- and three-finger drag gestures in settings. **Bild zentrieren** uses RustDesk's own **Reset canvas** command.
- **Type:** the Android keyboard stays on the bottom screen. Settings can show an extra row for Esc, Tab, Ctrl, Alt, Win and arrow keys.

## Compatibility and permissions

The app is for the arm64 AYN Thor and relies on AYN's firmware service (`pservice`) to create a virtual mouse and send key and touch events to the top display. It needs firmware that permits access to that service. It does not require installing a separate rooting tool. The overlay stays active until you close it and has a foreground notification with a stop action.

The canvas-reset button uses Android UI automation to inspect the RustDesk window and choose its menu item. That button was developed against RustDesk 1.5.3 and can stop working if a RustDesk update changes the menu. The app interface is currently in German.

## Updates and privacy

Open **⚙ → App-Updates** for the installed version or to check for an update. The app also checks GitHub when the touchpad starts. A newer release is shown in settings. Choosing **Update installieren** downloads the APK from this repository, verifies its SHA-256 checksum and opens Android's installation confirmation. Android verifies that the package is signed with the same key as the installed app.

The app has no analytics or accounts. Its network requests go to GitHub for release checks and APK downloads. It forwards input locally to RustDesk, which handles the connection to your computer. Thor RustDesk Input does not store or upload what you type.

## Build and verify

Use JDK 17, Android SDK Platform 34, Build Tools 36.0.0 and NDK `29.0.14206865`. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. For release signing and verifying a download, see [Release builds](release/README.md).

## License

[GNU General Public License v3.0 or later](LICENSE) with [additional terms under Section 7](ADDITIONAL_TERMS) for attribution and identifying forks. Third-party components keep their licenses in [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES). The license is also available under **⚙ → Über die App und Lizenz**.

Based on Thor Back Button Hero by Denis Steinhorst. [Thor Back Button Hero](https://github.com/denissteinhorst/thor-back-button-hero)

[apk]: https://github.com/denissteinhorst/thor-rustdesk-input/releases/latest/download/thor-rustdesk-input.apk
[release]: https://github.com/denissteinhorst/thor-rustdesk-input/releases/latest
