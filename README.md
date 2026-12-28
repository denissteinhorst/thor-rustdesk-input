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

## Is it safe?

The app needs more than an ordinary Android app, so here is what that means:

- **It runs code as root.** It uses the root service that AYN's firmware already provides (`pservice`) to start two small processes: a [native helper](app/src/main/cpp/inputhelper.c) that creates a virtual mouse, and an [input injector](app/src/main/java/dev/steinhorst/thorrustdeskinput/RootInjector.kt) that sends keys and touches to the top screen. You do not have to root the device or install anything else. Both accept only the app as their counterpart and end when you close the panel.
- **Overlay.** **Display over other apps** is used for the touchpad on the bottom screen; the app enables it through the same root service and otherwise opens Android's settings page. A notification with a stop action stays visible while the panel is open.
- **Screen content.** Only when you press **Bild zentrieren**, the app reads the RustDesk window through Android's UI automation to find and press its **Reset canvas** menu entry. It stores and sends nothing of it.
- **No tracking.** No analytics, no accounts. What you type is neither stored nor uploaded by this app. Your Android keyboard and RustDesk handle it under their own rules.
- **Network.** Only GitHub, for release checks and APK downloads.
- **Open source.** Every line is in this repository, and releases are built by GitHub Actions from it.

## Compatibility

Made for the AYN Thor (arm64, Android 11 or later). It relies on access to `pservice`, which works with the Thor's factory setting (SELinux permissive). With **Force SELinux** enabled, or on other devices, mouse and keyboard do not work.

**Bild zentrieren** was developed against RustDesk 1.5.3 and can stop working if a RustDesk update changes its menu. The app interface is in German.

## Updates

Open **⚙ → App-Updates** to see the installed version or check for a new one. The app also checks when the touchpad starts and marks the gear if a newer release exists. **Update installieren** downloads the APK from this repository, verifies its size and SHA-256 checksum and opens Android's installation confirmation. Android only accepts a package signed with the same key as the installed app.

## Verify your download

Each release includes `thor-rustdesk-input.apk.sha256`. The signing certificate's SHA-256 is in [release/signing-cert.sha256](release/signing-cert.sha256); see [Release builds](release/README.md#verify-the-apk).

## Troubleshooting

- **"App not installed"** over an earlier self-built version: uninstall it first. This deletes its settings.
- **Status shows "kein Root (pservice)"**: check that **Force SELinux** is off.
- **Wrong characters on the computer**: change the keyboard layout under **⚙**.

Found a bug? Please [open an issue](https://github.com/denissteinhorst/thor-rustdesk-input/issues/new?template=bug_report.yml). This is a small app I built for my own use; it is not developed as actively as Back Button Hero, but I fix bugs when they are reported. If you like it, a star is welcome.

## Build and verify

Use JDK 17, Android SDK Platform 34, Build Tools 36.0.0 and NDK `29.0.14206865`. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. For release signing and verifying a download, see [Release builds](release/README.md).

## License

Thor RustDesk Input is free software under the [GNU General Public License v3.0 or later](LICENSE) (GPL-3.0-or-later): you may use, study, share and change it, and every copy or modified version you pass on must stay under the same license and come with its source code.

[ADDITIONAL_TERMS](ADDITIONAL_TERMS) adds terms under section 7 of the GPL. If you distribute the app or a modified version:

- Keep the attribution to this project and to Thor Back Button Hero, and all copyright notices.
- Mark modified versions as different from the original; never present them as an official release.
- Use your own name, icon and Android application ID. The names and icons are not covered by the license.

Third-party components keep their own licenses, listed in [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES). The license texts are also in the app under **⚙ → Über die App und Lizenz**.

Based on [Thor Back Button Hero](https://github.com/denissteinhorst/thor-back-button-hero) by Denis Steinhorst: the way the app reaches AYN's root service comes from there. It is a separate app, not a fork.

[apk]: https://github.com/denissteinhorst/thor-rustdesk-input/releases/latest/download/thor-rustdesk-input.apk
[release]: https://github.com/denissteinhorst/thor-rustdesk-input/releases/latest
