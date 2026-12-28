#!/usr/bin/env python3
"""評価文を変換して、完全一致と文字誤りを数える。使い方: eval.py 辞書 評価.tsv [-v]"""
import sys, os, subprocess, tempfile, unicodedata
H = os.path.dirname(os.path.abspath(__file__))
norm = lambda s: unicodedata.normalize('NFKC', s)
rows = []
for l in open(sys.argv[2], encoding='utf8'):
    c = l.rstrip('\n').split('\t')
    if l.startswith('#'): continue
    if len(c) >= 4:
        if c[3].startswith(('Conversion Expected', 'Conversion Match')) and len(c[1]) >= 8: rows.append((c[1], norm(c[2])))
    elif len(c) == 2: rows.append((c[0], norm(c[1])))
p = subprocess.run([H + '/../engine/target/release/dkime', sys.argv[1], tempfile.mktemp()], input=''.join('C\t%s\n' % r for r, _ in rows), capture_output=True, text=True, env={'DKTIME': '1'})
out, cur, t = [], '', []
for l in p.stdout.splitlines():
    if l == '.': out.append(norm(cur)); cur = ''
    elif l[0] == 'S': cur += l.split('\t')[2].split(',', 2)[2]
    elif l[0] == 'T': t.append(int(l[2:]))
assert len(out) == len(rows), (len(out), len(rows), p.stderr)
def ed(a, b):
    r = list(range(len(b) + 1))
    for i, x in enumerate(a):
        q = [i + 1]
        for j, y in enumerate(b): q.append(min(r[j + 1] + 1, q[j] + 1, r[j] + (x != y)))
        r = q
    return r[-1]
good = sum(o == w for o, (_, w) in zip(out, rows))
print('%d 文 完全一致 %.1f%% 文字誤り %.2f%% 中央値 %dus' % (len(rows), 100 * good / len(rows), 100 * sum(ed(o, w) for o, (_, w) in zip(out, rows)) / sum(len(w) for _, w in rows), sorted(t)[len(t) // 2]))
if '-v' in sys.argv:
    for o, (r, w) in zip(out, rows):
        if o != w: print(r, '|', w, '|', o)
