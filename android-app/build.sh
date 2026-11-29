#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK:-../android-sdk}"
BT="${BT:-$SDK/bt/android-14}"
AJ="${AJ:-$SDK/pl/android-35/android.jar}"

rm -rf out
mkdir -p out/classes out/dex

find src -name '*.java' > out/sources.txt
echo "== javac"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -classpath "$BT/core-lambda-stubs.jar" -d out/classes @out/sources.txt

echo "== d8"
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$AJ" \
  --output out/dex $(find out/classes -name '*.class')

echo "== aapt2 compile"
"$BT/aapt2.exe" compile --dir res -o out/res.zip

echo "== aapt2 link"
"$BT/aapt2.exe" link -o out/unsigned.apk -I "$AJ" --manifest AndroidManifest.xml out/res.zip \
  --min-sdk-version 26 --target-sdk-version 33 --version-code 1 --version-name 1.1

echo "== add classes.dex"
python - <<'PY'
import zipfile, shutil
shutil.copy('out/unsigned.apk', 'out/withdex.apk')
with zipfile.ZipFile('out/withdex.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('out/dex/classes.dex', 'classes.dex')
PY

echo "== zipalign"
"$BT/zipalign.exe" -f 4 out/withdex.apk out/aligned.apk

echo "== sign"
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -alias androiddebugkey \
    -storepass android -keypass android -dname "CN=Android Debug,O=Android,C=US" \
    -keyalg RSA -keysize 2048 -validity 10000
fi
java -jar "$BT/lib/apksigner.jar" sign --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out out/paopao-wolf.apk out/aligned.apk

echo "== verify"
java -jar "$BT/lib/apksigner.jar" verify out/paopao-wolf.apk
ls -la out/paopao-wolf.apk
