#!/usr/bin/env python3
"""絵文字の絵を 1 つのファイル assets/emoji.jet に詰め、assets/emoji.txt に一覧を作る。
使い方: python3 tools/emoji.py <mozc の src/data> <端末の /system/fonts> [大きさ=40]
番号 1 つの絵文字だけ(後ろの FE0F は可)。組み合わせ(家族、肌の色、国旗)は入れない。
emoji.jet(拡張子は aapt に圧縮させないため): 'DKE1'、個数 u32、{番号 u32、位置 u32、長さ u16、印 u16}×個数、PNG の並び。すべてビッグエンディアン
印 1 = 端末のフォントにもある字なので、FE0F が続くときだけ絵にする"""
import io, os, struct, sys
here = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, here)
from PIL import Image, ImageDraw, ImageFont
from cmap import cmap
data, fonts = sys.argv[1:3]; size = int(sys.argv[3]) if len(sys.argv) > 3 else 40
ttf = os.path.join(here, '..', 'third', 'noto-emoji', 'NotoColorEmoji.ttf')
have = cmap(ttf)
can = set().union(*(cmap(os.path.join(fonts, f)) for f in ('DroidSans.ttf', 'DroidSansJapanese.ttf', 'DroidSansFallback.ttf')))
font = ImageFont.truetype(ttf, 109)
def group(c):
    if 0x1F600 <= c <= 0x1F64F and not 0x1F645 <= c <= 0x1F64F or c in (0x263A, 0x2639, 0x1F910, 0x1F920) or 0x1F911 <= c <= 0x1F917 or 0x1F922 <= c <= 0x1F925 or 0x1F927 <= c <= 0x1F92F or 0x1F970 <= c <= 0x1F97A or c in (0x1F9D0, 0x1F978, 0x1F979) or 0x1FAE0 <= c <= 0x1FAEF or 0x1F479 <= c <= 0x1F480 or c in (0x1F47F, 0x1F4A9, 0x2620, 0x1F916): return '顔'
    if 0x1F440 <= c <= 0x1F450 or 0x1F466 <= c <= 0x1F478 or 0x1F481 <= c <= 0x1F487 or 0x1F645 <= c <= 0x1F64F or c == 0x1F90C or 0x1F90F <= c <= 0x1F91F or c in (0x1F4AA, 0x1F926, 0x270A, 0x270B, 0x270C, 0x270D, 0x261D, 0x1F446) or 0x1F930 <= c <= 0x1F93E or 0x1F9B4 <= c <= 0x1F9BF or 0x1F9CD <= c <= 0x1F9DF or 0x1FAF0 <= c <= 0x1FAFF or 0x1FAC0 <= c <= 0x1FAC5 or c in (0x1F574, 0x1F575, 0x1F57A) or c in (0x1F590, 0x1F595, 0x1F596, 0x1F3C3, 0x1F3C4, 0x1F3C7, 0x1F3CA, 0x1F3CB, 0x1F3CC, 0x26F9, 0x1F6B6, 0x1F6B4, 0x1F6B5, 0x1F6A3, 0x1F6C0, 0x1F5E3, 0x1F464, 0x1F465): return '人・手'
    if 0x1F400 <= c <= 0x1F43F or 0x1F980 <= c <= 0x1F9AE or 0x1F330 <= c <= 0x1F335 or 0x1F337 <= c <= 0x1F344 or 0x1F300 <= c <= 0x1F321 or 0x1F324 <= c <= 0x1F32C or 0x2600 <= c <= 0x2604 or 0x1F940 <= c <= 0x1F940 or c in (0x26A1, 0x2614, 0x2B50, 0x26C4, 0x26C5, 0x26C8, 0x2744, 0x2618, 0x1F4AE, 0x1F490, 0x1F525, 0x1F4A7, 0x1F577, 0x1F578, 0x1F54A) or 0x1FAB0 <= c <= 0x1FABF or 0x1FACE <= c <= 0x1FACF: return '動物・天気'
    if 0x1F32D <= c <= 0x1F32F or 0x1F336 == c or 0x1F345 <= c <= 0x1F37F or 0x1F950 <= c <= 0x1F96F or 0x1F9C0 <= c <= 0x1F9CB or 0x1FAD0 <= c <= 0x1FADF or c in (0x2615, 0x1F382, 0x1F942, 0x1F943, 0x1F944, 0x1F52A): return '食べ物'
    if 0x1F680 <= c <= 0x1F6FF or 0x1F3D4 <= c <= 0x1F3F0 or 0x1F5FA <= c <= 0x1F5FF or c in (0x26EA, 0x26F2, 0x26F5, 0x26FD, 0x2693, 0x2708, 0x26F0, 0x26F1, 0x26F4, 0x26FA, 0x2668, 0x1F492, 0x1F54B, 0x1F54C, 0x1F54D): return '乗物・場所'
    if c < 0x3300 and c not in (0x231A, 0x231B, 0x23F0, 0x23F1, 0x23F2, 0x23F3, 0x260E, 0x2328, 0x26BD, 0x26BE, 0x26F3, 0x26F8, 0x26F7, 0x2702, 0x2709, 0x270F, 0x2712, 0x26CF, 0x2692, 0x2694, 0x2696, 0x2697, 0x2699, 0x26D3, 0x26B0, 0x26B1) or 0x1F100 <= c <= 0x1F2FF or 0x1F493 <= c <= 0x1F49F or 0x1F7E0 <= c <= 0x1F7F0 or 0x1F518 <= c <= 0x1F524 or 0x1F500 <= c <= 0x1F506 or 0x1F530 <= c <= 0x1F53D or 0x1F550 <= c <= 0x1F567 or c in (0x1F5A4, 0x1F90D, 0x1F90E, 0x1F4A2, 0x1F4A4, 0x1F4AF, 0x1F4AB, 0x1F4A5, 0x1F4AC, 0x1F4AD, 0x1F5E8, 0x1F5EF): return 'マーク'
    return '物'
kana = lambda r: ' '.join(dict.fromkeys(w for w in r.split() if all('ぁ' <= c <= 'ゖ' or c == 'ー' for c in w)))
pics, rows, none = {}, [], []
for l in open(os.path.join(data, 'emoji/emoji_data.tsv'), encoding='utf8'):
    if l.startswith('#'): continue
    f = l.rstrip('\n').split('\t'); cp = [int(x, 16) for x in f[0].split()]
    if len(cp) > 2 or len(cp) == 2 and cp[1] != 0xFE0F or 0x1F1E6 <= cp[0] <= 0x1F1FF: continue
    c = cp[0]
    if c not in have: none.append(f[0]); continue
    if c not in pics:
        im = Image.new('RGBA', (136, 128)); ImageDraw.Draw(im).text((0, 0), chr(c), font=font, embedded_color=True, anchor='lt')
        box = im.getbbox()
        if not box: none.append(f[0]); continue
        im = im.crop(box); m = max(im.size); sq = Image.new('RGBA', (m, m)); sq.paste(im, ((m - im.width) // 2, (m - im.height) // 2))
        sq = sq.resize((size, size), Image.LANCZOS).quantize(64, method=Image.Quantize.FASTOCTREE)
        b = io.BytesIO(); sq.save(b, 'PNG', optimize=True); pics[c] = (b.getvalue(), 1 if len(cp) == 2 and c in can else 0)
    rows.append((group(c), ''.join(map(chr, cp)), kana(f[2])))
order = ['顔', '人・手', '動物・天気', '食べ物', '乗物・場所', '物', 'マーク']
rows.sort(key=lambda r: (order.index(r[0]), r[0] == '顔' and not 0x1F600 <= ord(r[1][0]) <= 0x1F64F))   # 顔は笑顔から
out = open(os.path.join(here, '..', 'assets', 'emoji.txt'), 'w', encoding='utf8')
for r in rows: out.write('\t'.join(r) + '\n')
out.close()
keys = sorted(pics); at = 8 + 12 * len(keys); head = b''; body = b''
for c in keys:
    d, fl = pics[c]; head += struct.pack('>IIHH', c, at + len(body), len(d), fl); body += d
open(os.path.join(here, '..', 'assets', 'emoji.jet'), 'wb').write(b'DKE1' + struct.pack('>I', len(keys)) + head + body)
from collections import Counter
print(len(keys), '個', 8 + len(head) + len(body), 'bytes', Counter(r[0] for r in rows), '絵がない', len(none), none[:12])
print('組み合わせの違いで重なる番号', len(rows) - len(keys))
if os.environ.get('SHEET'):
    for g in order:
        l = [r[1] for r in rows if r[0] == g]; sh = Image.new('RGBA', (40 * 40, 42 * ((len(l) + 39) // 40)), (26, 33, 41, 255))
        for i, v in enumerate(l):
            q = Image.open(io.BytesIO(pics[ord(v[0])][0])).convert('RGBA'); sh.paste(q, (i % 40 * 40, i // 40 * 42), q)
        sh.save(os.path.join(os.environ['SHEET'], 'em_%d.png' % order.index(g)))
