#!/bin/sh
# Compile Nova sans Gradle. Usage : sh build.sh (Git Bash)
set -e
cd "$(dirname "$0")"
SDK="$LOCALAPPDATA/Android/Sdk"; BT="$SDK/build-tools/34.0.0"; JAR="$SDK/platforms/android-34/android.jar"
JDK="/c/Program Files/Android/Android Studio/jbr/bin"; export PATH="$JDK:$PATH"
rm -rf build && mkdir -p build/classes build/dex
"$BT/aapt2.exe" compile --dir res -o build/res.zip
"$BT/aapt2.exe" link -I "$JAR" --manifest AndroidManifest.xml -o build/unsigned.apk build/res.zip --java build/gen
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -classpath "$JAR" -d build/classes $(find src build/gen -name '*.java')
(cd build/classes && jar cf ../classes.jar .)
"$BT/d8.bat" --release --min-api 22 --lib "$JAR" --output build/dex build/classes.jar
(cd build/dex && jar uf ../unsigned.apk classes.dex)
"$BT/zipalign.exe" -f 4 build/unsigned.apk build/aligned.apk
[ -f nova.keystore ] || keytool -genkeypair -keystore nova.keystore -storepass novapass -keypass novapass -alias nova -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Nova" >/dev/null 2>&1
"$BT/apksigner.bat" sign --ks nova.keystore --ks-pass pass:novapass --key-pass pass:novapass --min-sdk-version 22 --out build/nova.apk build/aligned.apk
"$BT/apksigner.bat" verify --min-sdk-version 22 build/nova.apk && echo "OK -> build/nova.apk ($(wc -c < build/nova.apk) octets)"
