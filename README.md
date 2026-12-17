# PiEmu 0.3.1-beta1

PiEmu is an experimental Android frontend for a Raspberry Pi 3 Model B emulator.
This beta adds the Android-side QEMU engine package manager and defines the package contract for a future **upstream QEMU Android ARM64 port**.

> **Important:** this beta does not contain a QEMU Android binary and does not boot guest operating systems yet. The installer is real and validates downloads, but the release asset is intentionally not considered ready until an upstream QEMU build has passed the Android device checks documented in `docs/QEMU_ANDROID_PORT.md`.

## What works

- Dark home screen and Raspberry Pi branding.
- ARM32 (`armeabi-v7a`) and ARM64 (`arm64-v8a`) app/native-core APK build targets.
- Android Storage Access Framework import with persisted read permissions.
- Library cards, file metadata, details and removal.
- Settings for guest RAM/core preferences, HUD and keep-screen-awake.
- Host CPU and battery indicators.
- C++20 JNI board-information layer.
- QEMU engine installation dialog with download progress, cancellation, bounded ZIP extraction, ARM64 ELF/manifest validation, executable SHA-256 validation, `--version` launch check and a real `-machine help` check for `raspi3b`.
- Staged engine replacement with rollback attempt if post-install verification fails.
- Cross-file regression checks for ABI filters, JNI names, versions and engine contract.
- Separate engine package layout and packaging script for an already successful Android QEMU build.

## Audit fixes in 0.3.1-beta1

- The installer no longer points at a hard-coded, nonexistent release URL.
- Downloads and ZIP extraction have size/entry limits and cancellation checks.
- ZIP paths are checked against the staging directory.
- The QEMU executable must be an ARM64 ELF, match the manifest SHA-256, and pass
  both `--version` and `-machine help` checks (including `raspi3b`).
- Installation uses a staging directory and attempts to restore the previous engine
  if the final verification fails.
- The settings version now matches the Gradle version.
- Import is rejected if the document provider does not grant persistent read access.

## Not ready yet

- A working upstream QEMU binary compiled for Android/Bionic.
- QEMU main-loop/JNI integration and guest start/stop/pause.
- Serial console and graphical framebuffer output.
- Direct block-device access from Android document URIs without copying images.
- Confirmed boot of Raspberry Pi OS images.

The app deliberately does not claim that an imported image has booted. The first QEMU host engine target is ARM64 only; ARM32 APK support does not imply an ARM32 QEMU engine.

## Engine installation

The app expects a separately published Android/Bionic GitHub release asset named
`piemu-qemu-android-arm64.zip`. Its URL is supplied at build time through the Gradle
property `QEMU_ENGINE_URL`; by default this value is intentionally empty, so the app
will explain that no validated engine release is available instead of requesting a
nonexistent or placeholder URL. The ZIP must contain:

```text
engine.json
bin/qemu-system-aarch64
lib/*.so   # only if required
```

`engine.json` must declare `version`, `abi: arm64-v8a`, `machine: raspi3b` and `qemuSha256`. The installer rejects unsafe archive paths and refuses to report success if the binary cannot run `--version`.

The asset is not published by this beta because upstream QEMU does not list Android as a supported host platform. `QEMU_ENGINE_URL` is empty by default. See `docs/QEMU_ANDROID_PORT.md` for the actual porting gates. Do not create a fake or Linux-host binary under this Android asset name.

## Build the Android APK

Push to `main`, then open **GitHub → Actions → PiEmu Android Beta**. Download `PiEmu-0.3.1-beta1-arm32-arm64-debug` from the successful run.

The workflow checks that both `lib/armeabi-v7a/libpiemu.so` and `lib/arm64-v8a/libpiemu.so` are present in the APK.

Local requirements: JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1 and Gradle 8.9.

To configure a real, already-published engine package URL in a release build, pass
`-PQEMU_ENGINE_URL=https://.../piemu-qemu-android-arm64.zip`. Do not set this to a
Linux-host QEMU binary.

```bash
bash scripts/check-structure.sh
bash scripts/test-project-invariants.sh
bash scripts/test-native-core.sh
bash scripts/test-package-qemu-engine.sh
gradle :app:assembleDebug
```

## Package a successfully built Android QEMU engine

Once the upstream Android port has been built and tested on an Android ARM64 device:

```bash
scripts/package-qemu-engine.sh /path/to/android-install-prefix 10.x-piemu dist/piemu-qemu-android-arm64.zip
```

The script requires a working `qemu-system-aarch64 --version` and verifies that `raspi3b` appears in `-machine help` before packaging.
