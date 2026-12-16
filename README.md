# PiEmu 0.2.0-beta1

PiEmu is an experimental Android frontend for a Raspberry Pi 3 Model B emulator.
This beta establishes the app shell, image library, import flow, settings, and the native C++20 board-information layer.

> **Important beta limitation:** this APK does not yet boot guest operating systems. The QEMU `raspi3b` system backend is researched and documented, but is not linked into the Android app yet. The Start button deliberately reports this instead of pretending that a guest boot occurred.

## What works in this beta

- Dark, compact home screen based on the supplied PiEmu sketch.
- Raspberry Pi logo used for app branding and launcher icon.
- Import through Android's Storage Access Framework.
- Persisted read permission and library cards across app restarts.
- No duplicate copy of large `.img` files: the app keeps the original document URI.
- Card details, file size, format label, and remove-from-library action (long-press a card or use Details).
- Settings UI for guest RAM, CPU core count, HUD preference, and keep-screen-awake preference.
- Host device CPU and battery indicators in the header.
- C++20 JNI board-info layer.
- GitHub Actions workflow that builds one universal debug APK containing both `armeabi-v7a` (ARM32) and `arm64-v8a` (ARM64) native libraries, then verifies both are packaged.

## Not implemented yet

- QEMU system emulation inside the Android APK.
- Guest boot, SD controller integration, display/framebuffer output, input, audio, USB, networking, or snapshots.
- Decompression of `.xz`, `.gz`, or `.zip` imports.
- Automatic detection that a selected image is a valid Raspberry Pi boot image.

The library can currently store references to `.img`, `.img.xz`, `.img.gz`, `.iso`, `.qcow2`, `.elf`, `.bin`, and `.zip` files. Importing a file does not mean that the current beta can boot it.

## Target board

- Raspberry Pi 3 Model B
- Broadcom BCM2837
- Four ARM Cortex-A53 CPU cores
- ARMv8-A / AArch64
- 1 GiB target RAM

## Get an operating system image

Use the official Raspberry Pi OS downloads page:

<https://www.raspberrypi.com/software/operating-systems/>

Raspberry Pi OS Lite (64-bit) is listed by Raspberry Pi as compatible with the Pi 3B. Download it separately, then import the image into PiEmu. It is not bundled into the APK because the image is hundreds of megabytes and requires several gigabytes of storage after expansion.

Compatibility of a specific OS image with QEMU's emulated board still needs to be tested. An image made for physical hardware is not guaranteed to boot unchanged in an emulator.

## Build with GitHub Actions

1. Push this project to the `main` branch.
2. Open the repository's **Actions** tab.
3. Select **PiEmu Android Beta**.
4. Open the latest successful run.
5. Download the artifact named `PiEmu-0.2.0-beta1-arm32-arm64-debug`.
6. Extract the artifact and install `app-debug.apk` on an ARM32 or ARM64 Android device.

The APK is a **universal ARM build**: it contains both native ABIs, and Android loads the matching `libpiemu.so` for the device. Its size is not a measure of emulation capability: this beta does not bundle QEMU or a guest operating-system image yet, so its native library is still very small.

The workflow can also be started manually with **Run workflow**.

## Local build requirements

- JDK 17
- Android SDK Platform 35
- Android Build Tools 35.0.0
- Android NDK 27.2.12479018
- CMake 3.22.1
- Gradle 8.9

Then run:

```bash
bash scripts/check-structure.sh
gradle :app:assembleDebug
```

APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## QEMU research notes

See [`docs/QEMU_BACKEND_RESEARCH.md`](docs/QEMU_BACKEND_RESEARCH.md) before starting the backend integration. Keep the backend integration as a separately testable component rather than putting emulator internals into the Activity UI.
