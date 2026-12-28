#!/usr/bin/env python3
"""Mozc の辞書を、mmap でそのまま読める 1 つのファイルに固める。
使い方: pack.py <dictionary_oss> <出力> [コストの上限]
並び(すべてリトルエンディアン、各表は 4 バイト境界):
 見出し: "DKJ1", 表の数 u32, 表ごとの (位置 u32, 長さ u32)
 0 文字表 u16[256]  1 先頭 1 文字の範囲 u32[257]  2 鍵の位置の基準 u32  3 同差分 u16  4 鍵
 5 語の位置の基準 u32  6 同差分 u16  7 語  8 (左,右)の組 u16  9 行の対応 u16  10 列の対応 u16
 11 つながりの表 u8(値/64)  12 品詞の印 u8  13 特別な番号 u16
"""
import sys, glob, array, struct, collections
D, OUT, MAX = sys.argv[1], sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 99999

words = collections.defaultdict(list)
for f in sorted(glob.glob(D + '/dictionary0*.txt')):
    for l in open(f, encoding='utf8'):
        r, a, b, c, s = l.rstrip('\n').split('\t')[:5]
        if int(c) <= MAX and len(r) < 40 and len(s) < 60 and all(ord(x) < 0x10000 for x in r + s): words[r].append((int(c), int(a), int(b), s))

# 1 文字 1 バイトに収まるよう、めったに出ない文字を含む読みは外す
count = collections.Counter(c for r in words for c in r)
chars = sorted(c for c, _ in count.most_common(250)); ok = set(chars)
for r in [r for r in words if not ok.issuperset(r)]: del words[r]
code = {c: i + 1 for i, c in enumerate(chars)}
keys = sorted((bytes(code[c] for c in r), r) for r in words)

pairs = {}
def kata(r): return ''.join(chr(ord(x) + 0x60) if 'ぁ' <= x <= 'ゖ' else x for x in r)
kblob, eblob, koff, eoff = bytearray(), bytearray(), [], []
for k, r in keys:
    koff.append(len(kblob)); eoff.append(len(eblob)); kblob += k
    seen = set()
    for c, a, b, s in sorted(words[r]):
        if (a, b, s) in seen: continue
        seen.add((a, b, s))
        p = pairs.setdefault((a, b), len(pairs))
        if s == r: head, body = 0, b''
        elif s == kata(r): head, body = 1 << 6, b''
        else:
            t = 0   # 読みと同じ送りがなは、長さだけ持つ
            while t < 7 and t < min(len(r), len(s)) and r[-1 - t] == s[-1 - t]: t += 1
            q = s[:len(s) - t]
            n = len(q)
            head = 2 << 6 | t << 3 | min(n, 7)
            body = (bytes([n]) if n >= 7 else b'') + q.encode('utf-16-le')
        eblob += struct.pack('<HHB', p, c, head) + body
koff.append(len(kblob)); eoff.append(len(eblob))
def split(o):
    base = [o[i] for i in range(0, len(o), 64)]
    d = [o[i] - base[i // 64] for i in range(len(o))]
    assert max(d) < 65536, max(d)
    return array.array('I', base).tobytes(), array.array('H', d).tobytes()

first = [0] * 257
for k, _ in keys: first[k[0] + 1] += 1
for i in range(256): first[i + 1] += first[i]

m = array.array('H', map(int, open(D + '/connection_single_column.txt'))); N = m[0]; m = m[1:]
q = bytes(min(255, (v + 32) // 64) for v in m)
rows, rmap = {}, []
for i in range(N): rmap.append(rows.setdefault(q[i * N:i * N + N], len(rows)))
R = list(rows)
cols, cmap = {}, []
T = b''.join(R)
for j in range(N): cmap.append(cols.setdefault(T[j::N], len(cols)))
C = list(cols); W = len(C)
conn = bytearray(len(R) * W)
for j, c in enumerate(C): conn[j::W] = c

pos = {}
for l in open(D + '/id.def', encoding='utf8'):
    i, s = l.rstrip('\n').split(' ', 1); pos[int(i)] = s
def mark(s):
    f = s.split(','); v = 0
    head = f[0] in ('副詞', '連体詞', '接続詞', '感動詞', 'フィラー', '接頭詞') or \
        f[0] == '名詞' and f[1] not in ('非自立', '接尾', '特殊') or f[0] in ('動詞', '形容詞') and f[1] == '自立'
    if head: v |= 1                                   # ここから文節が始まりうる
    if f[0] == '接頭詞': v |= 2                       # 後ろにくっつく
    if s.startswith('名詞,数'): v |= 4
    if s.startswith('名詞,サ変接続'): v |= 8
    if s.startswith('動詞,自立') and 'サ変・スル' in s: v |= 16
    if f[0] == '記号': v |= 32
    if f[0] not in ('動詞', '形容詞', '助動詞', '接頭詞') or '基本形' in s: v |= 64   # ここで言い切れる(予測に出せる)
    return v
marks = bytes(mark(pos[i]) for i in range(N))
def find(p): return next(i for i in range(N) if pos[i].startswith(p))
special = [N, W, find('名詞,サ変接続'), find('名詞,数'), find('記号,句点'), find('記号,読点'), find('記号,一般'), find('名詞,一般')]
print({k: pos[k] for k in special[2:]})

kb, kd = split(koff); eb, ed = split(eoff)
tab = array.array('H', [0] + [ord(c) for c in chars] + [0] * (255 - len(chars))).tobytes()
parts = [tab, array.array('I', first).tobytes(), kb, kd, bytes(kblob), eb, ed, bytes(eblob),
         array.array('H', [x for p in pairs for x in p]).tobytes(), array.array('H', rmap).tobytes(), array.array('H', cmap).tobytes(),
         bytes(conn), marks, array.array('H', special).tobytes()]
head = b'DKJ1' + struct.pack('<I', len(parts)); at = len(head) + 8 * len(parts); body = bytearray()
for p in parts:
    head += struct.pack('<II', at + len(body), len(p)); body += p + b'\0' * (-len(p) % 4)
open(OUT, 'wb').write(head + body)
print('鍵', len(keys), '語', sum(map(len, words.values())), '組', len(pairs), '合計 %.1fMB' % ((len(head) + len(body)) / 1e6), [round(len(p) / 1e6, 2) for p in parts])
