# QEMU upstream Android port status

## Current state

PiEmu now has an Android-side engine package manager. It downloads a separately published ZIP, extracts it into the app-private directory, rejects unsafe ZIP paths, checks the declared Android ABI, verifies the SHA-256 of the executable, requires the `raspi3b` machine to be declared, marks the binary executable, and runs `qemu-system-aarch64 --version` before reporting installation success.

**This does not mean an Android QEMU binary is included yet.** The release asset URL configured in `QemuEngineManager` must not be published until a real upstream QEMU build for Android passes the checks below. The installer deliberately reports an HTTP error if that release asset does not exist.

## Why this is a separate porting task

QEMU upstream documents Linux, macOS, BSD and other host platforms, but Android is not listed as a supported host OS. Android uses Bionic rather than glibc and has different process, linker, filesystem and GUI integration constraints. A Linux `qemu-system-aarch64` executable is not an Android executable.

PiEmu's first engine target is **Android ARM64 (`arm64-v8a`)**. The APK can still contain ARM32 and ARM64 app code, but the initial QEMU host engine is ARM64 only. Building an ARM32-host engine is a separate target and must not be implied by the APK's ABI filters.

## Required upstream build gates

A build is not releasable until all of these are true:

1. Build from an unmodified, pinned QEMU upstream release/tag, with only documented Android portability patches kept separately.
2. Cross-compile for `aarch64-linux-android` using a pinned Android NDK API level.
3. Resolve and package every non-system shared dependency; do not rely on Termux or another app's private libraries.
4. Run the binary on an Android ARM64 device/emulator and capture `--version` output.
5. Run `-machine help` and confirm `raspi3b` is present.
6. Run a small known-good bare-metal test image and verify serial output on-device.
7. Preserve upstream license notices and publish the corresponding source/patches required by the applicable licenses.

The QEMU Android package format is:

```text
engine.json
bin/qemu-system-aarch64
lib/*.so   # only if the build needs non-system shared libraries
```

`engine.json` must contain `version`, `abi` (`arm64-v8a`), `machine` (including `raspi3b`) and `qemuSha256` (SHA-256 of the executable).

## Package an already successful Android build

```bash
scripts/package-qemu-engine.sh /path/to/android-install-prefix 10.x-piemu dist/piemu-qemu-android-arm64.zip
```

The packaging script refuses to create a package if the executable cannot run `--version` or does not advertise `raspi3b` in `-machine help`. It packages a build; it does not perform the Android port itself.

## Remaining integration work

- Implement the in-process QEMU main-loop/JNI bridge or a supported Android process runner after the Android binary exists.
- Connect Storage Access Framework image descriptors to QEMU's block layer without copying multi-gigabyte disk images.
- Add a serial console, framebuffer surface, input, lifecycle handling, clean stop/pause/resume and resource limits.
- Test actual Raspberry Pi OS images separately. The presence of `raspi3b` does not guarantee that every physical-board image boots unchanged.
