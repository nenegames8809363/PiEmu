# QEMU upstream Android port status

## Current state

PiEmu has an Android-side engine package manager. When a release URL is explicitly supplied at build time, it downloads a ZIP into app-private storage, applies download/extraction limits, rejects unsafe paths, checks the ARM64 ELF header and manifest ABI, verifies the executable SHA-256, runs `--version`, and checks `-machine help` for `raspi3b`. Installation is staged and attempts to restore the previous engine if final validation fails.

**This does not mean an Android QEMU binary is included yet.** `QEMU_ENGINE_URL` is intentionally empty by default. The installer reports that no validated engine is published rather than contacting a hard-coded placeholder URL.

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

To enable the installer in a build after publishing a tested package, pass the release URL as a Gradle project property, for example `-PQEMU_ENGINE_URL=https://github.com/nenegames8809363/PiEmu/releases/download/<tag>/piemu-qemu-android-arm64.zip`. The app accepts only HTTPS release URLs from that repository.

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

- Complete and test the upstream QEMU Android/Bionic port. This repository still does not contain a working Android QEMU binary or a QEMU cross-build workflow.
- Implement the in-process QEMU main-loop/JNI bridge or a supported Android process runner after the Android binary exists.
- Connect Storage Access Framework image descriptors to QEMU's block layer without copying multi-gigabyte disk images.
- Add a serial console, framebuffer surface, input, lifecycle handling, clean stop/pause/resume and resource limits.
- Test actual Raspberry Pi OS images separately. The presence of `raspi3b` does not guarantee that every physical-board image boots unchanged.
