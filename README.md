# PiEmu 0.3.0-beta1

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
- QEMU engine installation dialog with download progress, cancellation, safe ZIP extraction, ARM64 manifest validation, executable SHA-256 validation, `raspi3b` declaration check and `--version` launch check.
- Separate engine package layout and packaging script for an already successful Android QEMU build.

## Not ready yet

- A working upstream QEMU binary compiled for Android/Bionic.
- QEMU main-loop/JNI integration and guest start/stop/pause.
- Serial console and graphical framebuffer output.
- Direct block-device access from Android document URIs without copying images.
- Confirmed boot of Raspberry Pi OS images.

The app deliberately does not claim that an imported image has booted. The first QEMU host engine target is ARM64 only; ARM32 APK support does not imply an ARM32 QEMU engine.

## Engine installation

The app expects a separately published GitHub release asset:

`piemu-qemu-android-arm64.zip`

at the URL configured in `QemuEngineManager.java`. The ZIP must contain:

```text
engine.json
bin/qemu-system-aarch64
lib/*.so   # only if required
```

`engine.json` must declare `version`, `abi: arm64-v8a`, `machine: raspi3b` and `qemuSha256`. The installer rejects unsafe archive paths and refuses to report success if the binary cannot run `--version`.

The asset is not published by this beta because upstream QEMU does not list Android as a supported host platform. See `docs/QEMU_ANDROID_PORT.md` for the actual porting gates. Do not create a fake or Linux-host binary under this Android asset name.

## Build the Android APK

Push to `main`, then open **GitHub → Actions → PiEmu Android Beta**. Download `PiEmu-0.3.0-beta1-arm32-arm64-debug` from the successful run.

The workflow checks that both `lib/armeabi-v7a/libpiemu.so` and `lib/arm64-v8a/libpiemu.so` are present in the APK.

Local requirements: JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1 and Gradle 8.9.

```bash
bash scripts/check-structure.sh
gradle :app:assembleDebug
```

## Package a successfully built Android QEMU engine

Once the upstream Android port has been built and tested on an Android ARM64 device:

```bash
scripts/package-qemu-engine.sh /path/to/android-install-prefix 10.x-piemu dist/piemu-qemu-android-arm64.zip
```

The script requires a working `qemu-system-aarch64 --version` and verifies that `raspi3b` appears in `-machine help` before packaging.
