#!/usr/bin/env bash
# Compilação manual (aapt2 + javac + d8) para ambientes onde o worker do
# Gradle não sobe. O projeto Gradle continua sendo a fonte oficial.
set -euo pipefail
source "$HOME/workspace/toolchain/env.sh"
BT=$(ls -d "$HOME"/workspace/toolchain/android-sdk/build-tools/*/ | sort -V | tail -1); BT=${BT%/}
ANDROID_JAR="$HOME/workspace/toolchain/android-sdk/platforms/android-34/android.jar"
PROJ="$HOME/workspace/orbit-launcher"
OUT="$PROJ/build/manual"
rm -rf "$OUT"
mkdir -p "$OUT/flat" "$OUT/gen" "$OUT/classes" "$OUT/dex"

"$BT/aapt2" compile --dir "$PROJ/app/src/main/res" -o "$OUT/flat"
# aapt2 direto exige package no manifest; o Gradle usa namespace. Gera cópia temporária.
sed 's|<manifest |<manifest package="br.com.orbitlauncher.app" |' \
  "$PROJ/app/src/main/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/resources.apk" -I "$ANDROID_JAR" \
  --manifest "$OUT/AndroidManifest.xml" \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 7 --version-name 0.1.6 \
  "$OUT"/flat/*.flat

javac -source 17 -target 17 -cp "$ANDROID_JAR" -d "$OUT/classes" \
  $(find "$OUT/gen" "$PROJ/app/src/main/java" -name '*.java')

"$BT/d8" --min-api 26 --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

cp "$OUT/resources.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# Assinatura definitiva fora do projeto; senhas nunca impressas.
STORE_FILE=$(grep '^storeFile=' "$HOME/workspace/orbit-signing/signing.properties" | cut -d= -f2-)
STORE_PASS=$(grep '^storePassword=' "$HOME/workspace/orbit-signing/signing.properties" | cut -d= -f2-)
KEY_ALIAS=$(grep '^keyAlias=' "$HOME/workspace/orbit-signing/signing.properties" | cut -d= -f2-)
KEY_PASS=$(grep '^keyPassword=' "$HOME/workspace/orbit-signing/signing.properties" | cut -d= -f2-)
"$BT/apksigner" sign --ks "$STORE_FILE" --ks-pass "pass:$STORE_PASS" \
  --ks-key-alias "$KEY_ALIAS" --key-pass "pass:$KEY_PASS" \
  --out "$OUT/OrbitLauncher.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/OrbitLauncher.apk"
ls -lh "$OUT/OrbitLauncher.apk"
