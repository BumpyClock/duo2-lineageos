# Building the Android System Image

Run all commands from this repository root. The build targets an ARM64 LineageOS 24 `system.img` user build from pinned Android projects and versioned compatibility inputs.

## Host Requirements

Use a native Linux case-sensitive filesystem. A WSL2 Linux filesystem also works. Provide large free space for an Android platform build.

Install standard LineageOS and AOSP host packages together with `repo`, `git`, Git LFS, Python 3, JDK 17, `openssl`, `rsync`, `curl`, and `e2fsprogs` (`debugfs`). Install the Android SDK with platform `android-33` and `build-tools` `30.0.3` for TrebleApp.

## Sync and Prepare

Create an empty Android source directory outside this repository, such as `"$HOME/android-duo2"`, and point `ANDROID_HOME` at your SDK directory, such as `"$HOME/Android/Sdk"`.

```sh
bash build-tools/sync-duo.sh "$HOME/android-duo2"
ANDROID_HOME="$HOME/Android/Sdk" bash build-tools/build-duo.sh --prepare-only "$HOME/android-duo2"
```

Preparation reads `Archfx/duoVendor` HIDL files from pinned public upstream. No private stock vendor dump is stored in this repository.

## Build System Image

Run the full build once preparation succeeds. The default output is `out/target/product/duo2_gsi/system.img` in the Android source tree.

```sh
ANDROID_HOME="$HOME/Android/Sdk" bash build-tools/build-duo.sh "$HOME/android-duo2"
```

The build fetches GrapheneOS Camera 94. To reuse an existing APK, set `DUO_CAMERA_APK` to its path. Both routes verify the release hash.

## Scope and Verification Status

This repository provides system source only, so an existing stock boot, kernel, and vendor setup is still needed. Builds exclude GApps and preauthorized desktop ADB keys, and local APK signing keys stay in the Android source tree. APEX and AVB use the platform development configuration.

The public build uses `0.1` as the unofficial build ID. The handset walkthrough was recorded on an earlier engineering build. Source preparation passed twice against isolated checkouts of the 17 patched Android projects. A full build and handset boot from the public checkout remain unverified.

## Run the public checks

Run each script directly from the repository.

Check posture logic against the prepared production Java source using JDK 17. No phone is needed.

```sh
python3 tests/check_posture.py "$HOME/android-duo2"
```

When a Duo has local Overview open on the left (or substitute `right`), read Quickstep and window state over an already authorized `adb` connection. No device changes are made.

```sh
python3 tests/check_controls.py overview left
```

Check a transfer with your own local captures. Provide an uncropped 2754 by 1892 phone screenshot taken before a left-origin transfer and a recording that ends after the drop. This check inspects final pane placement, not animation quality.

```sh
uv run tests/check_transfer.py left before.png gesture.mp4
```

## Licenses and Notices

See [source origins](SOURCES.md) and [upstream notices](../LICENSES/).
