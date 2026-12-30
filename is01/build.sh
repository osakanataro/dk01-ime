#!/bin/bash
# IS01 用の APK を Linux で作る → build/is01/DKime.apk
# 変えられるもの: SDK、RUST（rustup と cargo の置き場所）、KEYSTORE、KEYSTORE_PASS
set -euo pipefail
cd "$(dirname "$0")/.."
SDK=${SDK:-$HOME/.cache/is01-sdk/usr/lib/android-sdk}; RUST=${RUST:-$HOME/.cache/is01-rust}
KEYSTORE=${KEYSTORE:-../dkime.keystore}; export KEYSTORE_PASS=${KEYSTORE_PASS:-android}
BT=$SDK/build-tools/debian; JAR=$SDK/platforms/android-23/android.jar; O=build/is01
[ -f "$JAR" ] || { echo "Android SDK がありません: $SDK" >&2; exit 1; }
# 鍵が違うと上書きで入れられず、学習と登録単語が消える。勝手に作り直さない
[ -f "$KEYSTORE" ] || { echo "署名の鍵がありません: $KEYSTORE" >&2; exit 1; }
[ -f build/english.txt ] || ./english.sh
if [ -d "$RUST/rustup" ]; then export RUSTUP_HOME=$RUST/rustup CARGO_HOME=$RUST/cargo PATH=$RUST/cargo/bin:$PATH; fi
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT      # 秘密鍵を一時的に取り出すので、必ず消す
rm -rf "$O"; mkdir -p "$O"/{classes,gen,assets}

sh engine/build.sh
cp engine/target/armv7-unknown-linux-musleabi/release/dkime assets/{signs.txt,emoji.txt,emoji.jet} build/english.txt "$O/assets/"
{ cat LICENSE; printf '\n========================================\n'; cat NOTICE; printf '\n======== Noto Emoji\n'; cat third/noto-emoji/LICENSE; printf '\n======== english.txt\n'; cat third/english-words/PROVENANCE.md; echo; cat third/english-words/SCOWL-Copyright.txt; printf '\n======== Rust, musl\n'; cat third/rust/NOTICE.txt; } > "$O/assets/licenses.txt"

LIBS=$(find "${SDK%/usr/lib/android-sdk}" -name '*.so*' -printf '%h\n' | sort -u | paste -sd:)
bt() { LD_LIBRARY_PATH=$LIBS "$BT/$1" "${@:2}"; }
bt aapt package -f -m -J "$O/gen" -M AndroidManifest.xml -S res -A "$O/assets" -I "$JAR" -F "$O/unsigned.apk"
find src "$O/gen" -name '*.java' > "$T/sources"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$JAR" -d "$O/classes" @"$T/sources"
java -cp "$BT/lib/dx.jar" com.android.dx.command.Main --dex --output="$O/classes.dex" "$O/classes"
(cd "$O" && LD_LIBRARY_PATH=$LIBS "$BT/aapt" add unsigned.apk classes.dex >/dev/null)

jarsigner -keystore "$KEYSTORE" -storepass:env KEYSTORE_PASS -sigalg SHA1withRSA -digestalg SHA1 -signedjar "$O/signed.apk" "$O/unsigned.apk" quick >/dev/null
keytool -importkeystore -srckeystore "$KEYSTORE" -srcstorepass:env KEYSTORE_PASS -destkeystore "$T/k.p12" -deststoretype PKCS12 -deststorepass:env KEYSTORE_PASS 2>/dev/null
openssl pkcs12 -in "$T/k.p12" -passin env:KEYSTORE_PASS -nodes -nocerts -out "$T/key.pem" 2>/dev/null
openssl pkcs12 -in "$T/k.p12" -passin env:KEYSTORE_PASS -nokeys -out "$T/cert.pem" 2>/dev/null
python3 is01/resign_v1.py "$O/signed.apk" "$O/v1.apk" "$T/key.pem" "$T/cert.pem"
bt zipalign -f 4 "$O/v1.apk" "$O/DKime.apk"
ls -l "$O/DKime.apk"
