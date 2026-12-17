#!/usr/bin/env bash
set -euo pipefail
CXX="${CXX:-c++}"
OUT="${TMPDIR:-/tmp}/piemu-native-core-test"
"$CXX" -std=c++20 -Wall -Wextra -Wpedantic -Werror \
  -I app/src/main/cpp/include \
  app/src/main/cpp/src/board.cpp tests/native_core_test.cpp \
  -o "$OUT"
"$OUT"
rm -f "$OUT"
echo "PASS: native board model test"
