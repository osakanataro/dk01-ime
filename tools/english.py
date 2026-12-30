#!/usr/bin/env python3
"""英字を打つ間の予測に使う一覧を作る。使い方: english.py en_50k.txt scowl.tar.gz 出力
どれだけ使うかは FrequencyWords、つづりと大文字の使い分けは SCOWL から取る。
osakarukan の crates/osakarukan-dict/src/english.rs と同じ選び方。出所は third/english-words/PROVENANCE.md"""
import math, re, sys, tarfile

LIMIT = 50000
LEVELS = [10, 20, 35, 40, 50, 55, 60, 70]
CAPITAL = 1000   # 同じつづりの普通の語があるとき、「May」のような大文字の語を後ろにする分
TABOO = """ass asswipe arse arsed bastard bitch bitched bitchin bitching bitchy bollock chink cock crappy cum dickhead dyke fag faggot
gook jizz kike negro porn porno prick rape retard slut slutty spic tit titty tranny twat wank whore""".split()
WORD = re.compile(r"[A-Za-z][A-Za-z']+")


def choose(counts, common, other, contractions, taboo, limit=LIMIT):
    total = max(1, sum(counts.values()))
    cost = lambda n: int(500 * math.log(total / n))
    def allowed(w):
        w = w.lower()
        if 'fuck' in w or 'shit' in w: return False
        return not any(w.endswith(e) and w[:len(w) - len(e)] in taboo for e in ('', 's', 'es'))
    chosen, halves = {}, set()
    for w in sorted(contractions):   # 回数の一覧では「don't」が「don」と「't」に分かれている
        low = w.lower(); i = low.index("'"); a, b = low[:i], low[i:]
        if a in counts and b in counts:
            chosen[w] = cost(min(counts[a], counts[b]))
            if b == "'t" and a != 'can': halves.add(a)
    for w in sorted(common) + sorted(other):
        low = w.lower()
        if low not in counts or not allowed(w): continue
        n = counts[low] // 100 if low in halves else counts[low]   # 「don」や「won」の回数は、ほとんどが「don't」と「won't」のもの
        chosen[w] = cost(max(1, n)) + (CAPITAL if w != low and low in common else 0)
    if len(chosen) > limit: return dict(sorted(chosen.items(), key=lambda x: (x[1], x[0]))[:limit])
    rest = sorted((l, len(w), w) for w, l in common.items() if w not in chosen and allowed(w))
    for l, _, w in rest[:limit - len(chosen)]: chosen[w] = cost(1) + 10 * l
    return chosen


def rows(chosen):
    out = set()
    for w, c in chosen.items():
        k = w.lower()
        if "'" in k: out.add((k.replace("'", ''), c, w))   # 「dont」と打っても「don't」を出せるように
        out.add((k, c, w))
    return ''.join('%s\t%s\t%d\n' % (k, '' if w == k else w, c) for k, c, w in sorted(out))


def main(freq, scowl, to):
    counts = {}
    for l in open(freq, encoding='utf8'):
        w, _, n = l.rstrip('\n').partition(' ')
        if n.isdigit(): counts[w] = int(n)
    files = {}
    with tarfile.open(scowl) as t:   # 展開せずに、要るものだけ読む
        for m in t:
            p = m.name.split('/')
            if m.isfile() and len(p) == 3 and p[1] in ('final', 'misc'): files[p[1] + '/' + p[2]] = t.extractfile(m).read().decode('latin-1')
    def read(kinds, own=False):
        out = {}
        for k in kinds:
            for l in LEVELS:
                for w in files.get('final/%s.%d' % (k, l), '').split('\n'):
                    w = w.strip()
                    if WORD.fullmatch(w) and (("'" in w) if own else not w.endswith("'s")): out.setdefault(w, l)
        assert out, kinds
        return out
    taboo = set(TABOO)
    for n in ('profane.1', 'profane.3', 'offensive.1', 'offensive.2'): taboo |= {x.strip().lower() for x in files['misc/' + n].split('\n')} - {''}
    chosen = choose(counts, read(['english-words', 'american-words']),
                    read(['english-upper', 'american-upper', 'english-proper-names', 'american-proper-names', 'english-abbreviations', 'british-words', 'british_z-words']),
                    read(['english-contractions'], True), taboo)
    assert len(chosen) == LIMIT, len(chosen)
    s = rows(chosen)
    open(to, 'w', encoding='ascii', newline='\n').write(s)
    print('英単語 %d、%d 行、%.0fKB' % (len(chosen), s.count('\n'), len(s) / 1000))


def test():
    """osakarukan にある確認と同じもの。"""
    c = choose({'the': 9000, 'don': 4000, "'t": 5000, 'may': 800, 'monday': 300, 'damn': 700, 'damns': 5, 'asses': 9, 'xyzzy': 900},
               {'the': 10, 'don': 50, 'may': 10, 'damn': 35, 'damns': 35, 'asses': 35, 'aardvark': 40}, {'May': 10, 'Monday': 10, 'Aachen': 50}, {"don't": 10, "y'all": 70}, {'damn', 'ass'})
    assert sorted(c) == ['May', 'Monday', 'aardvark', 'don', "don't", 'may', 'the'], sorted(c)
    assert c['may'] < c['May'] and c["don't"] < c['don'] and c['Monday'] < c['aardvark']
    assert "dont\tdon't\t" in rows(c) and "don't\t\t" in rows(c)
    print('english.py: ok')


if __name__ == '__main__': test() if sys.argv[1:] == ['--test'] else main(*sys.argv[1:])
