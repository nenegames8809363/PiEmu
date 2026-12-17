#!/usr/bin/env bash
set -euo pipefail

# Package a QEMU binary that has ALREADY been built for Android ARM64.
# This script intentionally does not pretend to cross-compile upstream QEMU.
PREFIX="${1:?Usage: package-qemu-engine.sh <android-install-prefix> [version]}"
VERSION="${2:-upstream-dev}"
if [[ ! "$VERSION" =~ ^[A-Za-z0-9._+-]+$ ]]; then
  echo "ERROR: version may contain only letters, numbers, dot, underscore, plus and hyphen." >&2
  exit 1
fi
BINARY="$PREFIX/bin/qemu-system-aarch64"
OUT="${3:-dist/piemu-qemu-android-arm64.zip}"

if [[ ! -x "$BINARY" ]]; then
  echo "ERROR: expected executable not found: $BINARY" >&2
  exit 1
fi

OUT="$(realpath -m "$OUT")"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$TMP/bin" "$TMP/lib" "$(dirname "$OUT")"
cp "$BINARY" "$TMP/bin/qemu-system-aarch64"
if [[ -d "$PREFIX/lib" ]]; then
  find "$PREFIX/lib" -maxdepth 1 \( -type f -o -type l \) -name '*.so*' -exec cp -L -t "$TMP/lib/" {} +
fi

"$TMP/bin/qemu-system-aarch64" --version > "$TMP/qemu-version.txt"
"$TMP/bin/qemu-system-aarch64" -machine help > "$TMP/machines.txt"
if ! grep -q 'raspi3b' "$TMP/machines.txt"; then
  echo "ERROR: this QEMU build does not advertise the raspi3b machine." >&2
  exit 1
fi
HASH="$(sha256sum "$TMP/bin/qemu-system-aarch64" | awk '{print $1}')"
cat > "$TMP/engine.json" <<JSON
{
  "version": "$VERSION",
  "abi": "arm64-v8a",
  "machine": "raspi3b",
  "qemuSha256": "$HASH",
  "upstream": "https://www.qemu.org/",
  "packageFormat": 1
}
JSON
rm -f "$OUT"
(cd "$TMP" && zip -qr "$OUT" .)
echo "Created $OUT"
