#!/usr/bin/env bash
set -euo pipefail

fail() { echo "FAIL: $*" >&2; exit 1; }
need() { grep -Fq -- "$2" "$1" || fail "$1 is missing: $2"; }

BUILD="app/build.gradle"
JAVA="app/src/main/java/com/nenegames/piemu/MainActivity.java"
ENGINE="app/src/main/java/com/nenegames/piemu/QemuEngineManager.java"
NATIVE="app/src/main/cpp/src/native-lib.cpp"
CMAKE="app/src/main/cpp/CMakeLists.txt"

need "$BUILD" "applicationId 'com.nenegames.piemu'"
need "$BUILD" "versionCode 4"
need "$BUILD" "versionName '0.3.1-beta1'"
need "$BUILD" "abiFilters 'armeabi-v7a', 'arm64-v8a'"
need "$BUILD" "buildConfigField 'String', 'QEMU_ENGINE_URL'"
need "$JAVA" 'infoRow("Versão", "0.3.1-beta1")'
need "$JAVA" 'BETA 0.3.1'
need "$JAVA" 'takePersistableUriPermission'
need "$JAVA" 'nativeBackendStatus()'
need "$JAVA" 'nativeBoardInfo()'
need "$NATIVE" 'Java_com_nenegames_piemu_MainActivity_nativeBackendStatus'
need "$NATIVE" 'Java_com_nenegames_piemu_MainActivity_nativeBoardInfo'
need "$CMAKE" 'src/board.cpp'
need "$CMAKE" 'src/native-lib.cpp'
need "$ENGINE" 'BuildConfig.QEMU_ENGINE_URL'
need "$ENGINE" 'MAX_DOWNLOAD_BYTES'
need "$ENGINE" 'MAX_EXTRACTED_BYTES'
need "$ENGINE" 'MAX_ZIP_ENTRIES'
need "$ENGINE" 'qemuSha256'
need "$ENGINE" 'raspi3b'
need "$ENGINE" 'ELF'
need "$ENGINE" '"-machine", "help"'
need "$ENGINE" 'qemu-engine-backup'
need '.github/workflows/android.yml' 'scripts/test-project-invariants.sh'
need '.github/workflows/android.yml' 'PiEmu-0.3.1-beta1-arm32-arm64-debug'

if grep -Fq 'releases/download/qemu-android-v0.1.0' "$ENGINE"; then
  fail "hard-coded placeholder QEMU release URL remains"
fi

bash -n scripts/check-structure.sh
bash -n scripts/package-qemu-engine.sh
bash -n scripts/test-project-invariants.sh

echo "PASS: cross-file project invariants and shell syntax"
