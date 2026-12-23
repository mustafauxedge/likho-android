#!/usr/bin/env bash
# Likho Android build without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Needs: JDK 17 + Android SDK (platforms;android-34, build-tools;34.0.0) in ./tools/sdk
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK:-$PWD/tools/sdk}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/likho-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  "$OUT/res.zip"

find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 17 -target 17 -encoding UTF-8 \
  -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

cd "$OUT"
zip -q likho-unsigned.apk -j dex/classes.dex
"$BT/zipalign" -f 4 likho-unsigned.apk likho-aligned.apk

# Debug keystore (personal sideload only). Kept in the project root, NOT in
# build/ — build/ is wiped above, and a fresh key each build would change the
# signature and block installing updates over the existing app.
KS="$PWD/../debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias likho -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Likho Personal, O=Mustafa, C=BD" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android \
  --out ../likho.apk likho-aligned.apk
"$BT/apksigner" verify --print-certs ../likho.apk | head -3
cp ../likho.apk ../../likho-android.apk
echo "APK: $(pwd)/../likho.apk and ../../likho-android.apk"
ls -la ../likho.apk
