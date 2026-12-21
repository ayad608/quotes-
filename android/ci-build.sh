#!/usr/bin/env bash
# Builds the wrapper APK and publishes it as a release asset.
# Runs on a GitHub Actions runner: java 17 and the Android SDK are already installed there.
set -euo pipefail
cd "$(dirname "$0")/.."

KS="${RUNNER_TEMP:-/tmp}/quotes.jks"
if [ -n "${KEYSTORE_B64:-}" ]; then
  echo "Using the stored release key."
  printf '%s' "$KEYSTORE_B64" | base64 -d > "$KS"
  export KEYSTORE_PASSWORD="${KEYSTORE_PASSWORD:?KEYSTORE_PASSWORD missing}"
else
  echo "No stored key yet: generating a fresh one for this build."
  PW="$(head -c 32 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)"
  keytool -genkeypair -v -keystore "$KS" -storepass "$PW" -keypass "$PW" \
    -alias quotes -keyalg RSA -keysize 2048 -validity 10950 \
    -dname "CN=Quotes App, O=Ayad, C=EG" >/dev/null
  export KEYSTORE_PASSWORD="$PW"
fi
export KEYSTORE_FILE="$KS" KEY_ALIAS=quotes KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"

gradle -p android assembleRelease --no-daemon --stacktrace

APK="android/app/build/outputs/apk/release/app-release.apk"
test -f "$APK"
cp "$APK" quotes-1.0.apk
ls -l quotes-1.0.apk
sha256sum quotes-1.0.apk

TAG="apk-v1.0"
if gh release view "$TAG" >/dev/null 2>&1; then
  gh release upload "$TAG" quotes-1.0.apk --clobber
else
  gh release create "$TAG" quotes-1.0.apk \
    --title "عروض الأسعار — تطبيق أندرويد 1.0" \
    --notes-file android/RELEASE_NOTES.md
fi
