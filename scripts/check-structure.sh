#!/usr/bin/env bash
set -euo pipefail

required_files=(
  "settings.gradle"
  "build.gradle"
  "app/build.gradle"
  "app/src/main/AndroidManifest.xml"
  "app/src/main/java/com/nenegames/piemu/MainActivity.java"
  "app/src/main/java/com/nenegames/piemu/QemuEngineManager.java"
  "docs/QEMU_ANDROID_PORT.md"
  "scripts/package-qemu-engine.sh"
  "scripts/test-project-invariants.sh"
  "scripts/test-native-core.sh"
  "scripts/test-package-qemu-engine.sh"
  "tests/native_core_test.cpp"
  "app/src/main/cpp/CMakeLists.txt"
  "app/src/main/cpp/src/native-lib.cpp"
  ".github/workflows/android.yml"
)

for file in "${required_files[@]}"; do
  if [[ ! -s "$file" ]]; then
    echo "ERROR: required file is missing or empty: $file" >&2
    exit 1
  fi
  echo "OK: $file"
done

echo "PiEmu project structure looks complete."
