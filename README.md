<a id="readme-top"></a>

<!-- SHIELDS -->
<div align="center">

[![Latest release][release-shield]][release-url]
[![License][license-shield]][license-url]

![Platform][platform-shield]
![Min SDK][minsdk-shield]
![Runtime dependencies][deps-shield]

<br />

<img src="docs/assets/launcher-icon.png" alt="Thor RustDesk Input app icon" width="160" />

</div>

# Thor RustDesk Input

> [!NOTE]
> **Run RustDesk on the top screen of your [AYN Thor](https://www.ayntec.com/products/ayn-thor) and use the bottom screen as a touchpad and keyboard.**
> Use the Android keyboard you already have, open a number pad, or bring up keys such as Ctrl, Alt, Tab and the arrows.
> <ins>No rooting needed. Free and open source.</ins>
>
> I don't earn anything from this app. If it helps you, a [star on GitHub](https://github.com/denissteinhorst/thor-rustdesk-input) would mean a lot.
>
> [Download the latest release][release-url] · [Download the APK][apk]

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
- **Open source.** Every line is in this repository, and each release is built from the source of its tag.

Details: [Verify your download](#verify-your-download)

## Compatibility

Made for the AYN Thor (arm64, Android 11 or later). It relies on access to `pservice`, which works with the Thor's factory setting (SELinux permissive). With **Force SELinux** enabled, or on other devices, mouse and keyboard do not work.

**Bild zentrieren** was developed against RustDesk 1.5.3 and can stop working if a RustDesk update changes its menu. The app interface is in German.

## Installing

This isn't on the Play Store. Grab the latest APK from [Releases](../../releases),
[verify it](#verify-your-download), install it, then:

1. If Android asks, allow APK installation for the app that opened the file.
2. Open [RustDesk](https://rustdesk.com/) on the **top screen** and connect to your computer.
3. Launch **Thor RustDesk Input** to open the touchpad on the **bottom screen**. Allow **Display over other apps** if Android asks.
4. Tap **Tastatur** or **Numpad** to type, **⚙** for settings, or **×** to close the panel. Match the remote keyboard layout to your computer in settings (German QWERTZ or US English QWERTY).

Under **⚙ → Updates & Projekt** you see the installed version and can check for a new one. The app also checks when the touchpad starts and marks the gear if a newer release exists. Tapping **… installieren** downloads the APK from this repository, verifies its size and SHA-256 checksum and opens Android's installation confirmation. Android only accepts a package signed with the same key as the installed app.

### Verify your download

Every release is signed with the same key, and GitHub shows a SHA-256 checksum next to each file.

| | |
|---|---|
| **Signing certificate SHA-256** | `a1224eca0410d81b35a3472aebe1a17143b9539dfffe1462e5b0fc4d17791518` |
| **APK checksum** | shown next to the file in each [release](../../releases), and in `thor-rustdesk-input.apk.sha256` |

Check the file before installing:

```sh
shasum -a 256 thor-rustdesk-input.apk
```

To check the signing key (`apksigner` is part of the Android SDK build tools):

```sh
apksigner verify --print-certs thor-rustdesk-input.apk
```

The certificate digest it prints must match the one above. An update signed with
a different key will not install over the existing app. If Android refuses an
update, don't force it. Open an issue instead.

## Troubleshooting & support

- **"App not installed"** over an earlier self-built version: uninstall it first. This deletes its settings.
- **Status shows "kein Root (pservice)"**: check that **Force SELinux** is off.
- **Wrong characters on the computer**: change the keyboard layout under **⚙**.

For bugs or ideas, [open an issue](https://github.com/denissteinhorst/thor-rustdesk-input/issues/new?template=bug_report.yml).
Include your Thor model, firmware version, app version and the steps to reproduce the problem.
There is no guaranteed response time.

## Building from source

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Requires JDK 17, the Android SDK (platform 34, build tools 36.0.0) and NDK `29.0.14206865`. `minSdk` is 30 (Android 11).

## Project documentation

- [Release builds](release/README.md)

## About this project

This app was built with AI assistance, using OpenAI's Codex (GPT-5.6 Sol) and Anthropic's Claude Code (Sonnet 5.6)
as the coding tools. The app icon was
likewise created with AI assistance. As a full-stack software engineer with several years of
professional experience, I put it together quickly, tested it on my own AYN Thor and use it myself,
and I fix bugs as I find them. It is not developed as actively as
[Back Button Hero](https://github.com/denissteinhorst/thor-back-button-hero). It is a hobby project and may
contain bugs; see [Troubleshooting & support](#troubleshooting--support) for how to report one and what
support to expect.

## Third-party licenses

The app contains Kotlin's standard library and JetBrains' annotations (Apache-2.0). The way it reaches
AYN's root service comes from [Thor Back Button Hero](https://github.com/denissteinhorst/thor-back-button-hero); it is a separate app, not a fork.
RustDesk runs as a separate app, and none of its code is included. Details: [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES).

## License

Thor RustDesk Input is free software. It is licensed under the [GNU General Public License v3.0 or later](LICENSE)
(GPL-3.0-or-later): you may use, study, share and change it, and every copy or modified version
you pass on must stay under the same license and come with its source code.

[ADDITIONAL_TERMS](ADDITIONAL_TERMS) adds terms under section 7 of the GPL. If you
distribute the app or a modified version:

- Keep the attribution **"Based on Thor RustDesk Input by Denis Steinhorst"** and **"Based on Thor Back Button Hero by Denis Steinhorst"** with their links wherever your version shows its license information, and keep all copyright notices.
- Mark modified versions as different from the original; never present them as the original or as
  an official release.
- Use your own name, logo and app icon (see [Trademark](#trademark)), and your own Android
  application ID.

## Trademark

The name "Thor RustDesk Input", the logo and the app icon identify the original project and are not covered
by the open source license. Forks and modified versions must use a different name, logo and app icon.

<!-- SHIELD DEFINITIONS -->
[release-shield]: https://img.shields.io/github/v/release/denissteinhorst/thor-rustdesk-input?style=for-the-badge
[release-url]: https://github.com/denissteinhorst/thor-rustdesk-input/releases/latest
[apk]: https://github.com/denissteinhorst/thor-rustdesk-input/releases/latest/download/thor-rustdesk-input.apk
[license-shield]: https://img.shields.io/github/license/denissteinhorst/thor-rustdesk-input?style=for-the-badge
[license-url]: https://github.com/denissteinhorst/thor-rustdesk-input/blob/main/LICENSE
[platform-shield]: https://img.shields.io/badge/platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white
[minsdk-shield]: https://img.shields.io/badge/min%20SDK-30%20(Android%2011)-3DDC84?style=for-the-badge
[deps-shield]: https://img.shields.io/badge/runtime%20dependencies-none-success?style=for-the-badge
