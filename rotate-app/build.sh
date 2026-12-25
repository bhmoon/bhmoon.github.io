#!/usr/bin/env bash
# Builds rotate.apk with the Android SDK tools only (no Gradle).
# Needs: JDK 17+, ANDROID_HOME with build-tools;36.0.0 and platforms;android-34.
# Signing: KEYSTORE (default ~/.android/rotate.jks) and KEYSTORE_PASS.
# Keep the keystore: updates must be signed with the same key.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?set ANDROID_HOME}" "${KEYSTORE_PASS:?set KEYSTORE_PASS}"
export KEYSTORE_PASS
KEYSTORE="${KEYSTORE:-$HOME/.android/rotate.jks}"
BT="$ANDROID_HOME/build-tools/36.0.0"
JAR="$ANDROID_HOME/platforms/android-34/android.jar"

rm -rf build && mkdir -p build/gen build/classes
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml --java build/gen \
    -o build/base.apk build/res.zip
javac -encoding UTF-8 --release 11 -classpath "$JAR" -d build/classes \
    $(find src build/gen -name '*.java')
"$BT/d8" --release --lib "$JAR" --min-api 26 --output build \
    $(find build/classes -name '*.class')
(cd build && jar uf base.apk classes.dex)
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk

if [ ! -f "$KEYSTORE" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass:env KEYSTORE_PASS \
        -alias rotate -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Rotate"
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS \
    --out rotate.apk build/aligned.apk
"$BT/apksigner" verify --verbose rotate.apk
