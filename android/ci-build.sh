#!/usr/bin/env bash
# Builds the «الوطنية» APK and uploads it to a GitHub release.
# Needs: JDK 11+ , Android build-tools 34 (aapt2, d8, zipalign, apksigner),
# platforms/android-34/android.jar, and the ecj compiler jar (Eclipse, EPL).
#   BT=<build-tools dir> PLAT=<android.jar> ECJ=<ecj.jar> ./ci-build.sh 1.1 3
set -euo pipefail
cd "$(dirname "$0")"
BT="${BT:?build-tools dir}"
PLAT="${PLAT:?android.jar path}"
ECJ="${ECJ:?ecj.jar path}"
VER="${1:-1.1}"
CODE="${2:-3}"
KS="${KEYSTORE_FILE:-keystore.jks}"

rm -rf build && mkdir -p build/gen build/classes build/dex
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$PLAT" --manifest AndroidManifest.xml --java build/gen \
  --min-sdk-version 24 --target-sdk-version 34 --version-code "$CODE" --version-name "$VER" build/res.zip
java -jar "$ECJ" -8 -nowarn -proc:none -cp "$PLAT" -d build/classes $(find src build/gen -name '*.java')
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib "$PLAT" \
  --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q -X ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
java -jar "$BT/lib/apksigner.jar" sign --ks "$KS" --ks-key-alias alwatania \
  --ks-pass "pass:${KEYSTORE_PASSWORD:?}" --key-pass "pass:${KEYSTORE_PASSWORD}" \
  --out "../quotes-$VER.apk" build/aligned.apk
java -jar "$BT/lib/apksigner.jar" verify "../quotes-$VER.apk"
"$BT/aapt2" dump badging "../quotes-$VER.apk" | head -3
sha256sum "../quotes-$VER.apk"
