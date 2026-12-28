#!/usr/bin/env python3
"""記号と顔文字の一覧 assets/signs.txt を作る。
使い方: python3 tools/signs.py <mozc の src/data> <端末から取り出した /system/fonts>
1 行 = 組、文字、読み(空白区切り)。端末のフォントで描けないものは落とす。"""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
from cmap import cmap
data, fonts = sys.argv[1:3]
can = set().union(*(cmap(os.path.join(fonts, f)) for f in ('DroidSans.ttf', 'DroidSansJapanese.ttf', 'DroidSansFallback.ttf'))) | {0x20}
ok = lambda s: all(ord(c) in can for c in s)
rows = lambda p: [l.rstrip('\n').split('\t') for l in open(os.path.join(data, p), encoding='utf8')][1:]
kana = lambda r: ' '.join(dict.fromkeys(w for w in r.split() if all('ぁ' <= c <= 'ゖ' or c == 'ー' for c in w)))
read = {}
for r in rows('symbol/symbol.tsv'):
    if len(r) > 2 and r[1] and r[1] not in read: read[r[1]] = kana(r[2])
TABS = {
 '記号': '、。・…ー～？！：；，．‥々〆〃〒※＊＠＃＆＿／＼｜＾´｀゛゜￥＄€£¢％‰§¶†‡°′″＋－×÷＝≠±＜＞≦≧≪≫≒≡∞√∴∵∀∃∂∇∑∫∝∠⊥⌒∈∋⊂⊃∪∩∧∨',
 'かっこ': '「」『』（）【】〈〉《》［］｛｝〔〕“”‘’〝〟＜＞«»',
 '矢印': '→←↑↓⇒⇐⇔⇑⇓↔↕↗↘↙↖⇄⇅↩↪↵↺↻⇨⇦⇧⇩➔☞☜',
 '図形': '○●◎□■△▲▽▼◇◆☆★♪♬♭♯♡♥♢♦♤♠♧♣✓✔✕✖☎☏♨♂♀▷▶◁◀◯▪▣▤▥▦▧▨▩◐◑⚀⚁⚂⚃⚄⚅♔♕♖♗♘♙♚♛♜♝♞♟',
 '数・単位': '①②③④⑤⑥⑦⑧⑨⑩⑪⑫⑬⑭⑮⑯⑰⑱⑲⑳ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩⅰⅱⅲⅳⅴⅵⅶⅷⅸⅹ½¼¾⅓⅔²³℃㎜㎝㎞㎡㎥㎎㎏㏄㍉㌔㌢㍍㌘㌧㍑㌫№℡㍻㍼㍽㍾㈱㈲㈹',
 '罫線': '─│┌┐└┘├┤┬┴┼━┃┏┓┗┛┣┫┳┻╋┠┨┯┷┿┝┥┰┸╂═║╔╗╚╝╠╣╦╩╬╭╮╯╰░▒▓█▁▂▃▄▅▆▇',
}
out = []
for t, cs in TABS.items():
    for c in dict.fromkeys(cs):
        if ok(c): out.append((t, c, read.get(c, '')))
        else: print('描けない', t, c)
# 読みの言葉で組に分ける。上から順に見て、最初に合った組に入れる
FACE = [
 ('あいさつ', 'さようなら さよなら ばいばい ごめん ごめんなさい すみません ぺこり おじぎ はーい おーい けいれい らじゃー おやすみ おはよう ありがとう よろしく たのむ おっす やあ ばんざい ぶい ぴーす ぐっ いいね いい'),
 ('泣く', 'なみだ なく しくしく えーん うるうる しょぼーん しょんぼり がっかり かなしい とほほ うっ ぶわっ'),
 ('怒る', 'むか いかり おこる ぷんぷん むきー じとっ じと じとー じろ ちっ ふまん がーん むっ'),
 ('驚く・焦る', 'びっくり びくっ ぎくっ あせ めがてん ぽかーん はっ えーと えっと うーん がくがく ぶるぶる はぁはぁ ぽりぽり ごくり はてな'),
 ('笑う', 'にこ にこっ にこにこ わーい うれしい てれ ぽっ うふふ あひゃ うぃんく にやり にやにや わくわく きゃー わらい'),
]
KIND = {'SMILE': '笑う', 'SADNESS': '泣く', 'SWEAT': '驚く・焦る', 'DISPLEASURE': '怒る'}
face = {k: [] for k in ('笑う', '泣く', '怒る', '驚く・焦る', 'あいさつ', '顔ほか')}
for r in rows('emoticon/emoticon.tsv'):
    r += ['', '']
    v, y = r[0].strip(), kana(r[1])
    if not v or not ok(v): continue
    w = set(y.split())
    t = next((k for k, x in FACE if w & set(x.split())), KIND.get(r[2].split(' ')[0], '顔ほか'))
    if v not in [x[0] for x in face[t]]: face[t].append((v, y))
print('ほか', [x for x in face['顔ほか']])
for t, l in face.items(): out += [(t, v, y) for v, y in l]
with open(os.path.join(os.path.dirname(__file__), '..', 'assets', 'signs.txt'), 'w', encoding='utf8') as f:
    for r in out: f.write('\t'.join(r) + '\n')
from collections import Counter
print(Counter(r[0] for r in out), len(out))
