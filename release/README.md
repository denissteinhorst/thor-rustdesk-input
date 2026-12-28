# Release builds

The Android package `dev.steinhorst.thorrustdeskinput` uses its own persistent release key. Keep the keystore and its password backed up in protected storage. Every release must use that same key so Android can install it as an update.

## Verify the APK

Run `apksigner verify --print-certs thor-rustdesk-input.apk`. Compare the displayed certificate SHA-256 with [signing-cert.sha256](signing-cert.sha256). To check the download against its release checksum, run `sha256sum -c thor-rustdesk-input.apk.sha256` in the folder with both files.

## Maintainers

The release workflow expects the repository secrets `RELEASE_KEYSTORE_BASE64` (the base64-encoded PKCS#12 file) and `RELEASE_KEYSTORE_PASSWORD`. The alias is `thor-rustdesk-input`, and the key and keystore use the same password. A local signed build uses `RELEASE_KEYSTORE_PATH` and `RELEASE_KEYSTORE_PASSWORD` in the environment with `./gradlew :app:assembleRelease`.

1. Set a higher `versionCode` for each update and set `versionName` to the new three-part version in [app/build.gradle.kts](../app/build.gradle.kts).
2. Push an annotated tag `v<versionName>` with the release notes in its message. The workflow tests the updater, verifies the signing certificate and creates a GitHub **draft** containing the APK and checksum.
3. Install and review the signed APK on the Thor. Publish the release from GitHub after approval. Keep the corresponding tag and sources available with the release.
4. The stable download URL and the built-in update check resolve once a stable release is published in the public repository. While the repository is private, use its authenticated release page or a local signed build for review.

A prototype or debug APK may already use the release application ID with a different signature. Android requires removing that installation before installing the signed release, which deletes its settings.

## Device review

Before publishing, verify the touchpad, Android keyboard, canvas reset and license screen on an AYN Thor. The full Android lint check reports two `SoonBlockedPrivateApi` errors for the existing `UiAutomation.connect` and `disconnect` calls in the root process. Test **Bild zentrieren** against the supported RustDesk version on the target firmware and record the result before release. Lint does not exercise that firmware-dependent path.
