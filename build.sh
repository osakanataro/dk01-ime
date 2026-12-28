#!/bin/sh
# build/ime.apk を作る。辞書は ./dict.sh で別に作り、SD カードの dkime/dict.bin に置く
# 変えられるもの: ANDROID_HOME、BUILD_TOOLS(版)、PLATFORM、JAVA_HOME、KEYSTORE、KEYSTORE_PASS
set -e
cd "$(dirname "$0")"
[ -f local.sh ] && . ./local.sh          # 自分の環境だけの設定(公開しない)
die() { echo "$1" >&2; exit 1; }

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"; [ -d "$SDK" ] || SDK="$HOME/Android/Sdk"
[ -d "$SDK" ] || die "Android SDK が見つかりません。ANDROID_HOME に場所を入れてください"
BT="$SDK/build-tools/${BUILD_TOOLS:-34.0.0}"; JAR="$SDK/platforms/${PLATFORM:-android-31}/android.jar"
[ -x "$BT/d8" ] || die "build-tools がありません: $BT"
[ -f "$JAR" ] || die "platform がありません: $JAR"
if [ -z "$JAVA_HOME" ] && [ -x /usr/libexec/java_home ]; then JAVA_HOME="$(/usr/libexec/java_home -v 17)"; fi
if [ -n "$JAVA_HOME" ]; then export JAVA_HOME; PATH="$JAVA_HOME/bin:$PATH"; fi
command -v javac >/dev/null || die "JDK(17 で確認)がありません"
command -v cargo >/dev/null || die "Rust がありません"

# 署名の鍵。同じ鍵で作らないと上書きで入れられず、消して入れ直すと覚えた言葉が消える
KEYSTORE="${KEYSTORE:-debug.keystore}"; export KEYSTORE_PASS="${KEYSTORE_PASS:-android}"
[ -f "$KEYSTORE" ] || keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASS" -alias dkime -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=dkime"

mkdir -p build/classes build/gen build/assets
engine/build.sh
cp -f engine/target/armv7-unknown-linux-musleabi/release/dkime build/assets/dkime
cp -f assets/signs.txt assets/emoji.txt assets/emoji.jet build/assets/
{ cat LICENSE; echo; echo "========================================"; cat NOTICE; echo; echo "======== Noto Emoji"; cat third/noto-emoji/LICENSE; echo; echo "======== Rust, musl"; cat third/rust/NOTICE.txt; } > build/assets/licenses.txt
"$BT/aapt" package -f -m -J build/gen -M AndroidManifest.xml -S res -A build/assets -I "$JAR" -F build/u.apk
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR" -d build/classes $(find src build/gen -name '*.java')
"$BT/d8" --release --min-api 4 --lib "$JAR" --output build $(find build/classes -name '*.class')
(cd build && "$BT/aapt" add u.apk classes.dex)
"$BT/zipalign" -f 4 build/u.apk build/a.apk
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --min-sdk-version 4 --v1-signing-enabled true --v2-signing-enabled false --v3-signing-enabled false --v4-signing-enabled false --out build/ime.apk build/a.apk
ls -l build/ime.apk
