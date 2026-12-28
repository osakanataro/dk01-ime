#!/bin/sh
# 辞書 build/dict.bin を作る。Mozc の辞書だけを、決まった版で取ってくる(git と python3 が要る)
# 手元に Mozc があるときは: MOZC=<mozc のフォルダ> ./dict.sh
set -e
cd "$(dirname "$0")"
URL="${MOZC_URL:-https://github.com/google/mozc.git}"; REV=83e3c2bc7dd937cdfaeefc12dffce68a1e4a58bb
WANT=e72ca7e518432bc74f89eb6638c1329a1a7dd43e42ca3d586bbf3a27368afeb8
mkdir -p build
if [ -z "$MOZC" ]; then
  MOZC=build/mozc
  if [ ! -f $MOZC/src/data/dictionary_oss/id.def ]; then
    git init -q $MOZC
    git -C $MOZC config remote.origin.url "$URL"
    git -C $MOZC config remote.origin.promisor true
    git -C $MOZC config remote.origin.partialclonefilter blob:none
    git -C $MOZC sparse-checkout set --no-cone /LICENSE /src/data/dictionary_oss/ /src/data/symbol/ /src/data/emoticon/ /src/data/emoji/
    git -C $MOZC fetch -q --depth 1 --filter=blob:none origin $REV
    git -C $MOZC checkout -q FETCH_HEAD
  fi
fi
python3 tools/pack.py "$MOZC/src/data/dictionary_oss" build/dict.bin
GOT=$(python3 -c 'import hashlib; print(hashlib.sha256(open("build/dict.bin","rb").read()).hexdigest())')
[ "$GOT" = "$WANT" ] && echo "できました: build/dict.bin(作者のものと同じ)" || echo "できました: build/dict.bin(作者のものと中身が違います。Mozc の版が違うときはこうなります)"
