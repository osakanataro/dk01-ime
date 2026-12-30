#!/bin/bash
# PC でできる確認をまとめて行う。先に is01/build.sh で APK を作っておく。MOZC_EVAL に評価文を入れると、変換の正しさも測る
set -euo pipefail
cd "$(dirname "$0")/.."
SDK=${SDK:-$HOME/.cache/is01-sdk/usr/lib/android-sdk}; RUST=${RUST:-$HOME/.cache/is01-rust}; DICT=${DICT:-../dict.bin}
if [ -d "$RUST/rustup" ]; then export RUSTUP_HOME=$RUST/rustup CARGO_HOME=$RUST/cargo PATH=$RUST/cargo/bin:$PATH; fi
(cd engine && cargo test -q && cargo build -q --release)
python3 tools/english.py --test
python3 is01/test/engine.py engine/target/release/dkime "$DICT" build/english.txt
O=build/is01/test; mkdir -p "$O"; JAR=$SDK/platforms/android-23/android.jar
javac -nowarn -Xlint:-options -encoding UTF-8 -cp "build/is01/classes:$JAR" -d "$O" is01/test/*Test.java
java -cp "$O:build/is01/classes:$JAR" lab.dk01.ime.LessonsTest
java -cp "$O:build/is01/classes:$JAR" lab.dk01.ime.RomajiTest
java -cp "$O:build/is01/classes:$JAR" lab.dk01.ime.SlipsTest
[ -z "${MOZC_EVAL:-}" ] || python3 tools/eval.py "$DICT" "$MOZC_EVAL"
