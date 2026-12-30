#!/usr/bin/env python3
"""変換役を PC で動かし、学習と英単語の予測を本物の辞書で確かめる。使い方: engine.py dkime dict.bin english.txt"""
import os, shutil, subprocess, sys, tempfile
exe, dic, eng = map(os.path.abspath, sys.argv[1:4])


class Ime:
    def __init__(self, folder): self.folder = folder; self.start()
    def start(self): self.p = subprocess.Popen([exe, dic, self.folder + '/learned.tsv'], stdin=subprocess.PIPE, stdout=subprocess.PIPE, encoding='utf8')
    def restart(self): self.p.stdin.close(); self.p.wait(); self.start()
    def ask(self, *f):
        self.p.stdin.write('\t'.join(map(str, f)) + '\n'); self.p.stdin.flush()
        out = []
        while (l := self.p.stdout.readline().rstrip('\n')) != '.':
            assert self.p.poll() is None, '変換役が落ちた'
            out.append(l)
        return out
    def convert(self, r, fixed=''):
        out = []
        for l in self.ask('C', r, fixed):
            f = l.split('\t'); out.append((f[1], [x.split(',', 2) for x in f[2:]]))
        return out
    def tops(self, r): return '|'.join(c[0][2] for _, c in self.convert(r))
    def pick(self, r, text):
        """1 文節に区切って選ぶ。"""
        reading, c = self.convert(r, len(r))[0]
        x = next(x for x in c if x[2] == text)
        self.ask('L', reading, text, x[0], x[1], 1)
    def words(self, w): return [l.split('\t')[1].split(',', 2)[2] for l in self.ask('W', w)]
    def predict(self, s): return [l.split('\t')[1].split(',', 2)[2] for l in self.ask('P', s)]


def same(got, want): assert got == want, '%r ではなく %r' % (want, got)


with tempfile.TemporaryDirectory() as t:
    shutil.copy(eng, t + '/english.txt')
    m = Ime(t)
    before = m.tops('はしをわたる')
    # 最後に選んだ語を先に
    for w in ('箸', '端', '橋'): m.pick('はし', w)
    same([x[2] for x in m.convert('はし')[0][1][:3]], ['橋', '端', '箸'])
    m.pick('はし', '箸')
    same([x[2] for x in m.convert('はし')[0][1][:3]], ['箸', '橋', '端'])
    # 助詞を付けて選んでも、ほかの助詞で効く
    m.pick('はしが', '端が')
    same(m.tops('はしに'), '端に'); same(m.tops('はし'), '端')
    order = [x[2] for x in m.convert('はし')[0][1][:3]]
    same(order, ['端', '箸', '橋'])
    m.restart(); same([x[2] for x in m.convert('はし')[0][1][:3]], order)
    same([w for w in m.predict('はし') if w in order][:1], ['端'])
    # 選ばずに確定しただけでは、順番は変わらない
    m.ask('L', 'はし', '橋', 1851, 1851, 0); same(m.tops('はし'), '端')
    # 活用の途中(「書いた」の「書い」)は 1 語として覚えない
    m.pick('かいた', next(x[2] for x in m.convert('かいた')[0][1] if x[2] in ('書いた', '描いた') and x[2] != m.tops('かいた')))
    assert not any(l.split('\t')[0] == 'かい' for l in m.ask('H')), m.ask('H')
    # 区切り直した所を 1 つの語として。終わりの助詞は除く
    was = m.tops('ざんかだい')
    a = m.convert('ざんかだいを', '2,4')
    x, y = next(c for c in a[0][1] if c[2] == '残'), next(c for c in a[1][1] if c[2] == '花台を')
    assert '残花台' not in was, was
    m.ask('J', 'ざんかだいを', '残花台を', x[0], y[1], 'かだいを', '花台を')
    assert 'ざんかだい\t残花台' in m.ask('H'), m.ask('H')
    same(m.tops('ざんかだい'), '残花台'); same(m.tops('ざんかだいが'), '残花台が')
    assert '残花台を' in m.tops('このざんかだいをとく').split('|'), m.tops('このざんかだいをとく')
    m.restart(); same(m.tops('ざんかだい'), '残花台')
    # 忘れれば戻る
    m.ask('F', 'ざんかだい', '残花台'); same(m.tops('ざんかだい'), was)
    # 英単語
    assert 'tomorrow' in m.words('tom'); same(m.words('monday')[0], 'Monday'); same(m.words('dont')[0], "don't")
    assert 'Hello' in m.words('Hel'); same(m.words('h'), []); same(m.words('zzzz'), [])
    last = m.words('com')[-1]
    m.ask('L', last.lower(), last, 1851, 1851, 1); same(m.words('com')[0], last)
    m.restart(); same(m.words('com')[0], last)
    m.ask('X'); same(m.tops('はしをわたる'), before); assert m.words('com')[0] != last
    # 一覧が古くなって詰め直しても、選んだ順は残る
    for w in ('箸', '端', '橋'): m.pick('はし', w)
    with open(t + '/learned.tsv', 'a') as f: f.write(''.join('てすと%d\tテスト\t1851\t1851\t0\n' % (i % 500) for i in range(9100)))
    m.restart(); same([x[2] for x in m.convert('はし')[0][1][:3]], ['橋', '端', '箸'])
    assert sum(1 for _ in open(t + '/learned.tsv')) < 1000
    m.restart(); same([x[2] for x in m.convert('はし')[0][1][:3]], ['橋', '端', '箸'])
    # 一覧が無くても動く
    os.remove(t + '/english.txt'); m.restart(); same(m.words('tom'), []); m.p.stdin.close(); m.p.wait()
with tempfile.TemporaryDirectory() as t:
    # ほかのアプリから読めない。前の版が作った、誰でも読めるファイルも直す
    os.umask(0)
    for n, l in ('learned.tsv', 'はし\t橋\t1851\t1851\t1\n'), ('user.tsv', 'ほげ\t保毛\tn\n'):
        open(t + '/' + n, 'w').write(l); os.chmod(t + '/' + n, 0o666)
    mode = lambda: {n: oct(os.stat(t + '/' + n).st_mode & 0o777) for n in os.listdir(t)}
    m = Ime(t); m.ask('P', 'はし'); same(set(mode().values()), {'0o600'})
    os.remove(t + '/learned.tsv'); m.ask('L', 'はし', '箸', 1851, 1851, 1); m.ask('A', 'ふが', '付賀', 'n'); m.ask('F', 'なし', '無し'); same(set(mode().values()), {'0o600'})
    # 壊れた行があっても、ほかは残る
    with open(t + '/learned.tsv', 'ab') as f: f.write(b'\xe3\x81\0\0\n' + 'はし\t端\t1851\t1851\t1\n'.encode() + b'\xe3\x81')
    m.restart(); same([x[2] for x in m.convert('はし')[0][1][:2]], ['端', '箸'])
    m.ask('F', 'はし', '端'); m.restart(); same(m.tops('はし'), '箸'); m.p.stdin.close(); m.p.wait()
    # 切れた辞書、細工した辞書では、終わるだけで暴れない
    good = open(dic, 'rb').read()
    word = lambda i: int.from_bytes(good[8 + i * 4:12 + i * 4], 'little')
    cmap = word(20)
    for bad in (b'', good[:50], good[:len(good) // 2], b'x' * 1000, good[:cmap] + b'\xff\xff' + good[cmap + 2:], good[:12] + b'\xff\xff\xff\x7f' + good[16:]):
        open(t + '/bad.bin', 'wb').write(bad)
        r = subprocess.run([exe, t + '/bad.bin', t + '/x.tsv'], input='C\tへんかん\n', capture_output=True, encoding='utf8')
        same((r.returncode, r.stdout), (1, ''))
print('engine: ok')
