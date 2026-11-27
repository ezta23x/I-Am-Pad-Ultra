#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK_DIR="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BUILD_TOOLS_DIR="$SDK_DIR/build-tools/36.0.0"

if [ ! -x "$BUILD_TOOLS_DIR/apksigner" ] || [ ! -x "$BUILD_TOOLS_DIR/zipalign" ]; then
  echo "Error: build-tools/36.0.0 not found under $SDK_DIR" >&2
  exit 1
fi

KS_PATH="$HOME/impad-keystore/impad-ultra-release.jks"
KEY_ALIAS=""
INPUT_APK="$ROOT/app/build/outputs/apk/release/app-release-unsigned.apk"
VERSION_NAME=$(grep -E 'versionName\s*=' "$ROOT/app/build.gradle.kts" | head -1 | sed -E 's/.*"([^"]+)".*/\1/')
VERSION_NAME="${VERSION_NAME:-1.1.0}"
OUT_APK="$HOME/Downloads/ImPad-Ultra-v${VERSION_NAME}-release.apk"

while [ $# -gt 0 ]; do
  case "$1" in
    --ks)
      KS_PATH="$2"
      shift 2
      ;;
    --alias)
      KEY_ALIAS="$2"
      shift 2
      ;;
    --in)
      INPUT_APK="$2"
      shift 2
      ;;
    --out)
      OUT_APK="$2"
      shift 2
      ;;
    -h|--help)
      echo "Usage: $0 [--ks <keystore>] [--alias <alias>] [--in <unsigned.apk>] [--out <signed.apk>]"
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 1
      ;;
  esac
done

if [ ! -f "$KS_PATH" ]; then
  echo "Error: Keystore not found: $KS_PATH" >&2
  exit 1
fi

if [ ! -f "$INPUT_APK" ]; then
  echo "Error: Unsigned release APK not found: $INPUT_APK" >&2
  echo "Run ./gradlew assembleRelease first." >&2
  exit 1
fi

ALIGNED_APK="$(mktemp "${TMPDIR:-/tmp}/impadultra-aligned.XXXXXX.apk")"
trap 'rm -f "$ALIGNED_APK"' EXIT

"$BUILD_TOOLS_DIR/zipalign" -p -f 4 "$INPUT_APK" "$ALIGNED_APK"

SIGN_ARGS=(
  sign
  --ks "$KS_PATH"
  --v1-signing-enabled true
  --v2-signing-enabled true
  --v3-signing-enabled true
  --out "$OUT_APK"
)
if [ -n "$KEY_ALIAS" ]; then
  SIGN_ARGS+=(--ks-key-alias "$KEY_ALIAS")
fi
SIGN_ARGS+=("$ALIGNED_APK")

"$BUILD_TOOLS_DIR/apksigner" "${SIGN_ARGS[@]}"
"$BUILD_TOOLS_DIR/apksigner" verify --verbose --print-certs "$OUT_APK"

mkdir -p "$ROOT/dist-release"
cp "$OUT_APK" "$ROOT/dist-release/ImPad-Ultra-v${VERSION_NAME}-release.apk"
echo "Signed APK written to: $OUT_APK"
