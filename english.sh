#!/bin/sh
# 英単語の一覧 build/english.txt を作る。元のデータは決まった版だけを使う(curl と python3 が要る)
set -e
cd "$(dirname "$0")"
mkdir -p build/english-words
get() { # URL ファイル SHA-256
  f="build/english-words/$2"
  [ -f "$f" ] || curl -fsSL -o "$f" "$1"
  echo "$3  $f" | sha256sum -c --quiet || { echo "内容が違います。消してからやり直してください: $f" >&2; exit 1; }
}
get https://raw.githubusercontent.com/hermitdave/FrequencyWords/525f9b560de45753a5ea01069454e72e9aa541c6/content/2018/en/en_50k.txt en_50k.txt 5351ff405b1126ef555791dd4d9798a48e3e9a501a9fc481a9da957752cfb458
get https://downloads.sourceforge.net/wordlist/scowl-2020.12.07.tar.gz scowl.tar.gz 5587667caa20c4891390c2d42dbb4d5c4c3f41bee77af1457ece3ba23fb859cc
python3 tools/english.py build/english-words/en_50k.txt build/english-words/scowl.tar.gz build/english.txt
