#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
COLOR_DIR="app/src/main/cpp/color_engine"
TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/cinema-color-engine.XXXXXX")"
trap 'rm -rf "$TMP_DIR"' EXIT

if ! command -v g++ >/dev/null 2>&1; then
  echo "ERROR: g++ is required for the host color-engine suite" >&2
  exit 2
fi
GXX_VERSION="$(g++ -dumpversion)"
if [[ "${GXX_VERSION%%.*}" -lt 12 ]]; then
  echo "ERROR: GCC 12 or newer is required; found g++ $GXX_VERSION" >&2
  exit 2
fi

SOURCES=(
  "$COLOR_DIR/transfer_functions.cpp"
  "$COLOR_DIR/color_matrices.cpp"
  "$COLOR_DIR/grade_processor_cpu.cpp"
  "$COLOR_DIR/sha256.cpp"
  "$COLOR_DIR/lut_engine.cpp"
  "$COLOR_DIR/scopes.cpp"
  "$COLOR_DIR/media_color_prober.cpp"
  "$COLOR_DIR/hevc_sps_probe.cpp"
  "$COLOR_DIR/color_engine_tests.cpp"
)
FLAGS=(-std=c++23 -Wall -Wextra -Wpedantic -O2 -I"$COLOR_DIR")
if [[ " ${CXXFLAGS:-} " == *" -ffast-math "* ]]; then
  echo "ERROR: -ffast-math is forbidden for verified color math" >&2
  exit 2
fi

echo "[1/4] Compile color-engine host suite with g++ $GXX_VERSION (no -ffast-math)"
g++ "${FLAGS[@]}" "${SOURCES[@]}" -o "$TMP_DIR/color_engine_tests"
echo "[2/4] Run numerical, LUT, scopes, ISO BMFF fixture/fuzz and std140 tests"
"$TMP_DIR/color_engine_tests"
echo "[3/4] Run the same host suite under AddressSanitizer and UndefinedBehaviorSanitizer"
g++ -std=c++23 -Wall -Wextra -Wpedantic -O1 -g -fsanitize=address,undefined -fno-omit-frame-pointer "-I$COLOR_DIR" "${SOURCES[@]}" -o "$TMP_DIR/color_engine_tests_sanitized"
"$TMP_DIR/color_engine_tests_sanitized"
echo "[4/4] Run Kotlin/JNI/GLSL/CMake source-level validator and LGPL script syntax check"
python3 tools/validate_color_engine_static.py
bash -n tools/build_ffmpeg_android.sh

SDK_PATH="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if command -v java >/dev/null 2>&1 && [[ -n "$SDK_PATH" && -d "$SDK_PATH" ]]; then
  echo "Android toolchain detected: running unit tests, assembleDebug and lintDebug"
  ./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon
  if ! ./gradlew :app:lintDebug --no-daemon; then
    python3 - <<'PY'
import glob
import xml.etree.ElementTree as ET
for report in sorted(glob.glob("app/build/reports/lint-results*.xml")):
    try:
        root = ET.parse(report).getroot()
    except ET.ParseError as exc:
        print(f"Could not parse lint report {report}: {exc}")
        continue
    for issue in root.findall("issue"):
        message = issue.get("message", "").replace("\\n", " ")
        issue_id = issue.get("id", "Lint")
        for location in issue.findall("location"):
            source = location.get("file", "unknown")
            line = location.get("line", "?")
            print(f"LINT_DETAIL: {source}:{line}: {issue_id}: {message}")
PY
    exit 1
  fi
  APK="app/build/outputs/apk/debug/app-debug.apk"
  if [[ ! -f "$APK" ]]; then
    echo "ERROR: expected APK missing after successful Gradle tasks: $APK" >&2
    exit 1
  fi
  python3 tools/check_elf_16k_alignment.py "$APK"
else
  echo "SKIP: Android Gradle tasks and ELF APK alignment check; JDK and/or Android SDK unavailable."
  echo "STATUS: STATICALLY_CHECKED_PENDING_ANDROID_BUILD"
fi
