#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$TMP/prefix/bin" "$TMP/prefix/lib"
cat > "$TMP/prefix/bin/qemu-system-aarch64" <<'QEMU'
#!/usr/bin/env bash
if [[ "${1:-}" == "--version" ]]; then
  echo "QEMU emulator version test-build"
  exit 0
fi
if [[ "${1:-}" == "-machine" && "${2:-}" == "help" ]]; then
  echo "raspi3b Raspberry Pi 3 Model B"
  exit 0
fi
exit 2
QEMU
chmod +x "$TMP/prefix/bin/qemu-system-aarch64"
printf 'fake shared object' > "$TMP/prefix/lib/libdummy.so.1"
ln -s libdummy.so.1 "$TMP/prefix/lib/libdummy.so"
"$ROOT/scripts/package-qemu-engine.sh" "$TMP/prefix" "test-1.0" "$TMP/engine.zip" >/dev/null
unzip -l "$TMP/engine.zip" | grep -q 'engine.json'
unzip -l "$TMP/engine.zip" | grep -q 'bin/qemu-system-aarch64'
unzip -l "$TMP/engine.zip" | grep -q 'lib/libdummy.so$'
unzip -l "$TMP/engine.zip" | grep -q 'lib/libdummy.so.1$'
unzip -p "$TMP/engine.zip" engine.json | grep -q '"abi": "arm64-v8a"'
unzip -p "$TMP/engine.zip" engine.json | grep -q '"machine": "raspi3b"'
echo "PASS: QEMU package script and shared-library symlink handling"
