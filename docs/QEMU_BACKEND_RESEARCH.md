# QEMU backend research for PiEmu

Research checked on 2026-12-16 against the official QEMU and Raspberry Pi documentation.

## Why QEMU is the likely backend

QEMU's official Arm system-emulation documentation lists the `raspi3b` machine. The documented model has four Cortex-A53 cores and 1 GiB of RAM, matching the Raspberry Pi 3 Model B target.

Official reference:

- https://www.qemu.org/docs/master/system/arm/raspi.html
- https://www.qemu.org/docs/master/system/target-arm.html

The `raspi3b` model implements a useful set of devices, including the interrupt controller, DMA, clock/reset controller, system timer, GPIO, serial ports, RNG, framebuffer, USB host, SD/MMC host, thermal sensor, mailbox, SPI, and I2C.

The QEMU documentation also lists missing devices, including PWM. Therefore, the virtual board is not a cycle-accurate or complete reproduction of every Raspberry Pi 3 peripheral.

## OS image source

Raspberry Pi's official operating-system download page:

- https://www.raspberrypi.com/software/operating-systems/

Raspberry Pi OS Lite 64-bit is listed as compatible with Raspberry Pi 3B. It is a sensible image to experiment with after the backend exists, but compatibility with QEMU's `raspi3b` model must be tested. A physical-board image is not automatically bootable in every emulator.

## Integration work still required

1. Choose a QEMU release and review its license obligations and Android host portability.
2. Build the `aarch64-softmmu` system emulator for Android arm64, or create a supported in-process QEMU integration. A Linux-host `qemu-system-aarch64` binary is not an Android backend.
3. Keep QEMU's licensing notices and source-offer obligations with distributed builds.
4. Define a JNI boundary for start, stop, pause, resume, serial output, and framebuffer delivery.
5. Connect imported Storage Access Framework documents to QEMU's block backend without copying multi-gigabyte images unnecessarily.
6. Test small bare-metal kernels and known Linux images before advertising Raspberry Pi OS boot support.
7. Add lifecycle management, resource limits, clean shutdown, and clear failure messages.

## Important distinction

The current beta's C++ library only describes the target board and reports that QEMU is not linked. It is not a CPU instruction emulator or a machine emulator. The UI intentionally does not report a successful boot.
