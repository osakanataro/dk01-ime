//! 読みを、いちばん自然につながる語の並びに直す。
use crate::dict::{kata, Dict, Word};
use crate::learn::Learn;

const NONE: u32 = u32::MAX;
const FAR: i32 = i32::MAX / 2;

#[derive(Clone, Copy)]
struct Node { s: u16, e: u16, lid: u16, rid: u16, cost: i32, at: u32, learned: u32, best: i32, prev: u32 }

pub struct Segment { pub from: usize, pub to: usize, pub cands: Vec<Cand> }
#[derive(Clone)]
pub struct Cand { pub text: String, pub lid: u16, pub rid: u16, pub cost: i32, pub stem: Option<Stem> }
/// 助詞などを除いた語。候補の先頭からの長さ(読みは文字数、表記はバイト数)と、終わりの品詞。
#[derive(Clone, Copy)]
pub struct Stem { pub reading: usize, pub text: usize, pub rid: u16 }

/// 使い回す作業場所。打つたびに確保し直さない。
#[derive(Default)]
pub struct Conv {
    codes: Vec<u8>, nodes: Vec<Node>, starts: Vec<(u32, u32)>, ends: Vec<Vec<u32>>,
    tails: Vec<(u16, i32, u32)>, heads: Vec<(u16, u16, i32, u32)>, seen: Vec<u16>, seen_r: Vec<u16>,
}

fn class(c: char) -> u8 {
    match c {
        '0'..='9' | '０'..='９' => 1,
        'a'..='z' | 'A'..='Z' | 'ａ'..='ｚ' | 'Ａ'..='Ｚ' => 2,
        'ぁ'..='ゖ' | 'ー' | 'ァ'..='ヶ' => 0,
        _ => 3,
    }
}

impl Conv {
    /// fixed: 先頭からの文節の長さ(使う人が区切りを直した分)。ここでは語がまたがない。
    fn lattice(&mut self, d: &Dict, learn: &Learn, r: &[char], fixed: &[usize]) {
        let n = r.len();
        self.codes.clear();
        self.codes.extend(r.iter().map(|&c| d.code(c)));
        self.nodes.clear();
        self.starts.clear();
        let mut wall = 0;                 // 次の区切り。語はこれを越えない
        let mut walls = fixed.iter();
        let sp = d.special;
        for i in 0..n {
            if i == wall { wall = walls.next().map_or(n, |&l| (i + l.max(1)).min(n)); }
            let limit = if wall > i { wall } else { n };
            let from = self.nodes.len() as u32;
            let nodes = &mut self.nodes;
            d.prefixes(&self.codes[i..limit], |len, key| d.words(key, |w: Word| nodes.push(Node {
                s: i as u16, e: (i + len) as u16, lid: w.lid, rid: w.rid, cost: w.cost as i32, at: w.at, learned: NONE, best: FAR, prev: NONE })));
            learn.prefixes(&r[i..limit], |len, id, it| nodes.push(Node {
                s: i as u16, e: (i + len) as u16, lid: it.lid, rid: it.rid, cost: it.cost, at: NONE, learned: id, best: FAR, prev: NONE }));
            let (c, mut e) = (class(r[i]), i + 1);
            if c == 1 || c == 2 { while e < limit && class(r[e]) == c { e += 1; } }
            let (id, cost) = match (c, r[i]) {
                (1, _) => (sp[3], 3000), (2, _) => (sp[2], 5000),
                (3, '。' | '．' | '.') => (sp[4], 1000), (3, '、' | '，' | ',') => (sp[5], 1000), (3, _) => (sp[6], 2000),
                _ => (sp[2], 12000),
            };
            nodes.push(Node { s: i as u16, e: e as u16, lid: id, rid: id, cost, at: NONE, learned: NONE, best: FAR, prev: NONE });
            self.starts.push((from, self.nodes.len() as u32));
        }
        self.starts.push((self.nodes.len() as u32, self.nodes.len() as u32));
    }

    /// 前から順に、各語までのいちばん安い道を決める。
    fn walk(&mut self, d: &Dict, n: usize) -> (i32, u32) {
        while self.ends.len() <= n { self.ends.push(Vec::new()); }
        for e in &mut self.ends[..=n] { e.clear(); }
        if self.seen.is_empty() { self.seen = vec![u16::MAX; d.special[1] as usize]; self.seen_r = vec![u16::MAX; d.special[0] as usize]; }
        for i in 0..=n {
            // 同じ品詞で終わる語は、いちばん安い 1 つだけを相手にすればよい
            self.tails.clear();
            if i == 0 { self.tails.push((0, 0, NONE)); }
            for &k in &self.ends[i] {
                let x = &self.nodes[k as usize];
                let s = &mut self.seen_r[x.rid as usize];
                if *s == u16::MAX { *s = self.tails.len() as u16; self.tails.push((x.rid, x.best, k)); }
                else { let t = &mut self.tails[*s as usize]; if x.best < t.1 { t.1 = x.best; t.2 = k; } }
            }
            for t in &self.tails { self.seen_r[t.0 as usize] = u16::MAX; }
            if self.tails.is_empty() { continue; }
            self.tails.sort_unstable_by_key(|t| t.1);
            let (a, b) = self.starts[i];
            self.heads.clear();
            if i == n { self.heads.push((0, d.col(0), FAR, NONE)); }
            for x in &mut self.nodes[a as usize..b as usize] {
                let c = d.col(x.lid);
                let s = &mut self.seen[c as usize];
                if *s == u16::MAX { *s = self.heads.len() as u16; self.heads.push((x.lid, c, FAR, NONE)); }
            }
            let worst = 255 * 64;
            let mut bar = FAR;            // これより高い相手は、どことつながっても勝てない
            for t in &self.tails {
                if t.1 > bar { break; }
                let row = d.row(t.0);
                let mut top = 0;
                for h in self.heads.iter_mut() {
                    let v = t.1 + unsafe { *row.get_unchecked(h.1 as usize) } as i32 * 64;
                    if v < h.2 { h.2 = v; h.3 = t.2; }
                    top = top.max(h.2);
                }
                bar = top.min(t.1 + worst);
            }
            if i == n { return (self.heads[0].2, self.heads[0].3); }
            for k in a..b {
                let x = &mut self.nodes[k as usize];
                let h = self.heads[self.seen[d.col(x.lid) as usize] as usize];
                x.best = h.2 + x.cost;
                x.prev = h.3;
                self.ends[x.e as usize].push(k);
            }
            for h in &self.heads { self.seen[h.1 as usize] = u16::MAX; }
        }
        (FAR, NONE)
    }

    fn text(&self, d: &Dict, learn: &Learn, r: &[char], k: u32, out: &mut String) {
        let x = &self.nodes[k as usize];
        if x.learned != NONE { out.push_str(&learn.items[x.learned as usize].text); }
        else if x.at != NONE { d.surface(x.at, &r[x.s as usize..x.e as usize], out); }
        else { out.extend(&r[x.s as usize..x.e as usize]); }
    }

    /// 「会議を」の「会議」のように、後ろに付属語だけが続く語。活用の途中では切らない。
    fn stem(&self, d: &Dict, learn: &Learn, r: &[char], path: &[u32]) -> Option<Stem> {
        let own = path.iter().rposition(|&k| d.mark(self.nodes[k as usize].lid) & 1 != 0)?;
        if own + 1 == path.len() || d.mark(self.nodes[path[own] as usize].rid) & 64 == 0 { return None; }
        let mut text = String::new();
        for &k in &path[..=own] { self.text(d, learn, r, k, &mut text); }
        let (a, b) = (&self.nodes[path[0] as usize], &self.nodes[path[own] as usize]);
        Some(Stem { reading: (b.e - a.s) as usize, text: text.len(), rid: b.rid })
    }

    /// 候補 text から助詞などを除いた語。前に覚えた語に左右されないよう、辞書だけで調べる。
    pub fn stem_of(&mut self, d: &Dict, reading: &str, text: &str) -> Option<Stem> {
        let r: Vec<char> = reading.chars().take(300).collect();
        let l = self.convert(d, &Learn::default(), &r, &[r.len()], 40);
        l.first()?.cands.iter().find(|c| c.text == text)?.stem
    }

    /// 最後に選んだ語を先に。選んだことのない候補は、今の並びのまま後に続く。
    fn recall(&self, learn: &Learn, r: &[char], s: &mut Segment) {
        let reading: String = r[s.from..s.to].iter().collect();
        for x in learn.chosen(&reading) {
            if s.cands.iter().all(|c| c.text != x.text) { s.cands.push(Cand { text: x.text.clone(), lid: x.lid, rid: x.rid, cost: x.cost, stem: None }); }
        }
        s.cands.sort_by_cached_key(|c| {
            let part = c.stem.map_or(0, |p| learn.when(&r[s.from..s.from + p.reading].iter().collect::<String>(), &c.text[..p.text]));
            std::cmp::Reverse(part.max(learn.when(&reading, &c.text)))
        });
    }

    /// 文節の切れ目か。前の語の終わりの品詞と、次の語の始まりの品詞で決める。
    fn cut(&self, d: &Dict, a: &Node, b: &Node) -> bool {
        let (p, q) = (d.mark(a.rid), d.mark(b.lid));
        q & 1 != 0 && p & 2 == 0 && !(p & 4 != 0 && q & 4 != 0) && !(p & 8 != 0 && q & 16 != 0)
    }

    pub fn convert(&mut self, d: &Dict, learn: &Learn, r: &[char], fixed: &[usize], want: usize) -> Vec<Segment> {
        if r.is_empty() { return Vec::new(); }
        self.lattice(d, learn, r, fixed);
        let (_, mut k) = self.walk(d, r.len());
        let mut path = Vec::new();
        while k != NONE { path.push(k); k = self.nodes[k as usize].prev; }
        path.reverse();
        let mut out = Vec::new();
        let (mut a, mut at) = (0, 0);     // 文節の始まり(path の中の番号)と、直した区切りの位置
        let mut walls = fixed.iter().map(|&l| { at += l.max(1); at.min(r.len()) }).collect::<Vec<_>>();
        walls.dedup();
        for i in 1..=path.len() {
            let end = self.nodes[path[i - 1] as usize].e as usize;
            let hard = walls.contains(&end);
            let soft = walls.last().map_or(true, |&w| end > w);
            if i == path.len() || hard || soft && self.cut(d, &self.nodes[path[i - 1] as usize], &self.nodes[path[i] as usize]) {
                let left = if a == 0 { 0 } else { self.nodes[path[a - 1] as usize].rid };
                let right = if i == path.len() { 0 } else { self.nodes[path[i] as usize].lid };
                let mut s = self.segment(d, learn, r, &path[a..i], left, right, want);
                self.recall(learn, r, &mut s);
                out.push(s);
                a = i;
            }
        }
        out
    }

    /// 1 文節の候補。前後の文節を今のままとして、中の並びを安い順に出す。
    fn segment(&self, d: &Dict, learn: &Learn, r: &[char], path: &[u32], left: u16, right: u16, want: usize) -> Segment {
        let (from, to) = (self.nodes[path[0] as usize].s as usize, self.nodes[path[path.len() - 1] as usize].e as usize);
        let mut top = Cand { text: String::new(), lid: self.nodes[path[0] as usize].lid, rid: self.nodes[path[path.len() - 1] as usize].rid, cost: 0, stem: self.stem(d, learn, r, path) };
        for &k in path { self.text(d, learn, r, k, &mut top.text); }
        let mut cands = vec![top];
        if want > 1 {
            // 位置ごとに、安い道を数本だけ残して進める
            const KEEP: usize = 12;
            struct Way { cost: i32, node: u32, prev: (u16, u16), lid: u16 }
            let mut ways: Vec<Vec<Way>> = (from..=to).map(|_| Vec::new()).collect();
            ways[0].push(Way { cost: 0, node: NONE, prev: (0, 0), lid: 0 });
            let mut done: Vec<(i32, usize, usize)> = Vec::new();
            for i in from..to {
                ways[i - from].sort_by_key(|w| w.cost);
                // 表記が違う道を残したいので、品詞が同じでも捨てない
                ways[i - from].truncate(if i == from { 1 } else { KEEP });
                let (a, b) = self.starts[i];
                for k in a..b {
                    let x = &self.nodes[k as usize];
                    if x.e as usize > to { continue; }
                    for w in 0..ways[i - from].len() {
                        let p = &ways[i - from][w];
                        let rid = if p.node == NONE { left } else { self.nodes[p.node as usize].rid };
                        let cost = p.cost + d.link(rid, x.lid) + x.cost;
                        let lid = if p.node == NONE { x.lid } else { p.lid };
                        ways[x.e as usize - from].push(Way { cost, node: k, prev: ((i - from) as u16, w as u16), lid });
                    }
                }
            }
            let last = to - from;
            for (w, x) in ways[last].iter().enumerate() {
                done.push((x.cost + d.link(self.nodes[x.node as usize].rid, right), last, w));
            }
            done.sort_unstable();
            for &(cost, mut i, mut w) in done.iter().take(want * 8) {
                if cands.len() >= want { break; }
                let (lid, rid) = (ways[i][w].lid, self.nodes[ways[i][w].node as usize].rid);
                let mut ks = Vec::new();
                while ways[i][w].node != NONE { ks.push(ways[i][w].node); (i, w) = (ways[i][w].prev.0 as usize, ways[i][w].prev.1 as usize); }
                let mut text = String::new();
                ks.reverse();
                for &k in &ks { self.text(d, learn, r, k, &mut text); }
                if cands.iter().all(|c| c.text != text) { cands.push(Cand { text, lid, rid, cost, stem: self.stem(d, learn, r, &ks) }); }
            }
            let id = d.special[7];
            for text in [r[from..to].iter().collect::<String>(), r[from..to].iter().map(|&c| kata(c)).collect()] {
                if cands.iter().all(|c| c.text != text) { cands.push(Cand { text, lid: id, rid: id, cost: 9000, stem: None }); }
            }
        }
        Segment { from, to, cands }
    }
}
