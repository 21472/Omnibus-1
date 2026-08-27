#!/usr/bin/env bash
# Builds omnibus.apk straight from source: javac -> D8 -> aapt2 -> zipalign
# -> apksigner. No Gradle, no Android Studio, no Google Maven repo needed.
# See README.md for why, and for what to install first.
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
D8_JAR="tools/r8.jar"
D8_URL="https://storage.googleapis.com/r8-releases/raw/9.5.0-dev/r8.jar"
PKG_PATH="com/omnibus/bustracker"

if [ ! -f "$ANDROID_JAR" ]; then
  echo "Missing $ANDROID_JAR — install it with:" >&2
  echo "  sudo apt-get install android-sdk-build-tools android-sdk-platform-tools android-sdk-platform-23" >&2
  exit 1
fi

if [ ! -f "$D8_JAR" ]; then
  echo "== fetching D8 (dexer) jar =="
  mkdir -p tools
  curl -sS -o "$D8_JAR" "$D8_URL"
fi

echo "== syncing webapp source into assets =="
mkdir -p assets
cp ../webapp/omnibus.html assets/omnibus.html
cp "$([ -f server-config.properties ] && echo server-config.properties || echo server-config.properties.example)" assets/server-config.properties

rm -rf obj dex compiled app-unsigned.apk app-with-dex.apk app-aligned.apk omnibus.apk
mkdir -p obj dex compiled

echo "== javac =="
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
  -d obj "src/$PKG_PATH/MainActivity.java"

echo "== d8 (dex) =="
java -cp "$D8_JAR" com.android.tools.r8.D8 --lib "$ANDROID_JAR" --output dex --min-api 21 \
  obj/$PKG_PATH/*.class

echo "== aapt2 compile resources =="
aapt2 compile --dir res -o compiled/res.zip

echo "== aapt2 link (resources + manifest + assets) =="
aapt2 link -o app-unsigned.apk -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
  -R compiled/res.zip -A assets --auto-add-overlay

echo "== add classes.dex =="
cp app-unsigned.apk app-with-dex.apk
(cd dex && zip -X -0 ../app-with-dex.apk classes.dex)

echo "== zipalign =="
zipalign -f -p 4 app-with-dex.apk app-aligned.apk

echo "== sign (debug key, generated on first run — see README) =="
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -v -keystore debug.keystore -storepass omnibus123 -alias omnibusdebugkey \
    -keypass omnibus123 -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Omnibus,OU=Class Project,O=Omnibus,L=NA,S=NA,C=US"
fi
apksigner sign --ks debug.keystore --ks-pass pass:omnibus123 --key-pass pass:omnibus123 \
  --out omnibus.apk app-aligned.apk

echo "== verify =="
apksigner verify --verbose omnibus.apk
aapt dump badging omnibus.apk | head -8

echo "Built: $(pwd)/omnibus.apk"
