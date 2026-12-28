#!/bin/bash
# Fridge Hub — manual build-tools pipeline (no Gradle).
# aapt package -> javac -> d8 (min-api 26, modern devices) -> zipalign
# -> apksigner (debug key) -> verify + badging
set -euo pipefail

source "$HOME/workspace/tools/android-env.sh"
cd "$(dirname "$0")"

BT="$ANDROID_HOME/build-tools/34.0.0"
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
SRC=app/src/main
BUILD=build
OUT=Fridge-Hub.apk
# ZXing core (QR setup sharing v2.8.0, Apache 2.0 — see
# THIRD_PARTY_NOTICES.md). Fetched with curl from Maven Central:
#   curl -o libs/zxing-core-3.5.3.jar \
#     https://repo1.maven.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar
ZXING=libs/zxing-core-3.5.3.jar
[ -f "$ZXING" ] || { echo "missing $ZXING (see curl line above)"; exit 1; }

rm -rf "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"

echo "== aapt: package resources + generate R.java =="
# -A assets: v2.16.0 bundles the Inter fonts (first assets the app
# has ever shipped; without the flag aapt silently drops them).
"$BT/aapt" package -f \
    -M "$SRC/AndroidManifest.xml" \
    -S "$SRC/res" \
    -A "$SRC/assets" \
    -I "$AJAR" \
    -J "$BUILD/gen" \
    -F "$BUILD/unsigned.apk"

echo "== javac =="
javac -encoding UTF-8 --release 8 -cp "$AJAR:$ZXING" -d "$BUILD/classes" \
    $(find "$SRC/java" "$BUILD/gen" -name '*.java')

echo "== d8 (min-api 26) =="
"$BT/d8" --min-api 26 --lib "$AJAR" --output "$BUILD/dex" \
    $(find "$BUILD/classes" -name '*.class') "$ZXING"

echo "== add classes.dex =="
cp "$BUILD/unsigned.apk" "$BUILD/staged.apk"
( cd "$BUILD/dex" && "$BT/aapt" add ../staged.apk classes.dex >/dev/null )

echo "== zipalign + sign =="
"$BT/zipalign" -f 4 "$BUILD/staged.apk" "$BUILD/aligned.apk"
"$BT/apksigner" sign \
    --ks "$HOME/.android/debug.keystore" \
    --ks-pass pass:android --key-pass pass:android \
    --out "$OUT" "$BUILD/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --print-certs "$OUT"
"$BT/aapt" dump badging "$OUT" | head -8
ls -la "$OUT"
