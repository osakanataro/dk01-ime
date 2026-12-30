//! 使う人が選び直した変換と、確定した言葉を覚える。1 行 = 読み、表記、左、右、選び直した回数、使った順。
use std::collections::HashMap;
use std::io::Write;
use std::os::unix::fs::{OpenOptionsExt, PermissionsExt};
use std::path::Path;

pub struct Item { pub reading: String, pub text: String, pub lid: u16, pub rid: u16, pub cost: i32, picked: u32, chosen: u64, used: u64, pub user: Option<char>, pub learned: bool }

impl Item {
    /// 選び直した読みは強く、登録しただけの単語は少し控えめに。1 文字の読みは別の語を壊しやすいので弱め。
    fn price(&self) -> i32 { (if self.picked > 0 { 1500 } else { 2500 }) + if self.reading.chars().count() <= 1 { 2000 } else { 0 } }
}

/// 打った言葉が入るので、ほかのアプリから読めないようにする。1.6 では、何も指定しないと誰でも読み書きできてしまう。
fn private() -> std::fs::OpenOptions { let mut o = std::fs::OpenOptions::new(); o.create(true).mode(0o600); o }
fn lock(p: &Path) { if p.exists() { let _ = std::fs::set_permissions(p, std::fs::Permissions::from_mode(0o600)); } }

/// 途中で電源が落ちるなどして壊れた行は捨て、残りを活かす。
fn read(p: &Path) -> String {
    let s = String::from_utf8_lossy(&std::fs::read(p).unwrap_or_default()).into_owned();
    if !s.contains(['\u{fffd}', '\0']) { return s; }
    s.lines().filter(|l| !l.contains(['\u{fffd}', '\0'])).map(|l| format!("{l}\n")).collect()
}

fn replace(to: &Path, s: &str) -> std::io::Result<()> {
    let tmp = to.with_extension("part");
    let mut f = private().write(true).truncate(true).open(&tmp)?;
    lock(&tmp);
    f.write_all(s.as_bytes())?;
    f.sync_all()?;
    std::fs::rename(tmp, to)
}

#[derive(Default)]
pub struct Learn { pub items: Vec<Item>, by: HashMap<String, Vec<u32>>, path: String, clock: u64, lines: usize, longest: usize, last: usize, noun: u16, verbal: u16 }

const MOST: usize = 3000;

impl Learn {
    /// noun と verbal は、登録した単語に付ける品詞(名詞一般とサ変接続)の番号。
    pub fn open(path: &str, noun: u16, verbal: u16) -> Learn {
        let mut l = Learn { path: path.into(), noun, verbal, ..Default::default() };
        lock(Path::new(path));
        lock(&l.user_path());
        for (r, t, k) in l.words() {
            let id = if k == 's' { verbal } else { noun };
            let i = l.put(&r, &t, id, id, false);
            l.items[i].user = Some(k);
            l.items[i].cost = l.items[i].price();
        }
        for line in read(Path::new(path)).lines() {
            l.lines += 1;
            let f: Vec<&str> = line.split('\t').collect();
            if f.len() == 5 { if let (Ok(a), Ok(b)) = (f[2].parse(), f[3].parse()) { l.put(f[0], f[1], a, b, f[4] == "1"); let n = l.last; l.items[n].learned = true; } }
        }
        if l.lines > MOST * 3 { let _ = l.pack(); }
        l
    }

    fn put(&mut self, reading: &str, text: &str, lid: u16, rid: u16, picked: bool) -> usize {
        self.clock += 1;
        self.longest = self.longest.max(reading.chars().count());
        let ids = self.by.entry(reading.to_string()).or_default();
        let id = match ids.iter().find(|&&i| self.items[i as usize].text == text) {
            Some(&i) => i,
            None => {
                self.items.push(Item { reading: reading.into(), text: text.into(), lid, rid, cost: 0, picked: 0, chosen: 0, used: 0, user: None, learned: false });
                ids.push(self.items.len() as u32 - 1);
                self.items.len() as u32 - 1
            }
        };
        let x = &mut self.items[id as usize];
        x.used = self.clock;
        if x.user.is_none() { x.lid = lid; x.rid = rid; }
        if picked { x.picked += 1; x.chosen = self.clock; }
        // 同じ読みで別の表記を選び直したら、前に選んだほうは引っ込める
        if picked { for &i in ids.iter() { if i != id { self.items[i as usize].picked = 0; } } }
        for &i in ids.iter() {
            let x = &mut self.items[i as usize];
            x.cost = x.price();
        }
        self.last = id as usize;
        id as usize
    }

    pub fn commit(&mut self, reading: &str, text: &str, lid: u16, rid: u16, picked: bool) {
        if reading.is_empty() || reading.contains(['\t', '\n']) || text.contains(['\t', '\n']) { return; }
        let i = self.put(reading, text, lid, rid, picked);
        self.items[i].learned = true;
        if let Ok(mut f) = private().append(true).open(&self.path) {
            let _ = writeln!(f, "{reading}\t{text}\t{lid}\t{rid}\t{}", picked as u8);
            self.lines += 1;
        }
    }

    /// 新しいものだけ残して書き直す。途中で落ちても元が残るよう、別名に書いてから置き換える。
    fn pack(&mut self) -> std::io::Result<()> {
        let mut v: Vec<&Item> = self.items.iter().filter(|x| x.learned).collect();
        v.sort_by_key(|x| std::cmp::Reverse((x.picked > 0, x.used)));
        v.truncate(MOST);
        v.sort_by_key(|x| x.used);
        let tmp = format!("{}.part", self.path);
        let mut f = std::io::BufWriter::new(private().write(true).truncate(true).open(&tmp)?);
        lock(Path::new(&tmp));
        // 選んだ順と使った順の両方が、読み直したときに元どおりになるように書く
        let mut log: Vec<(u64, &Item, u8)> = Vec::new();
        for x in &v {
            if x.chosen > 0 { log.push((x.chosen, x, 1)); }
            if x.used > x.chosen { log.push((x.used, x, 0)); }
        }
        log.sort_by_key(|e| e.0);
        for (_, x, picked) in &log { writeln!(f, "{}\t{}\t{}\t{}\t{picked}", x.reading, x.text, x.lid, x.rid)?; }
        f.into_inner().map_err(|e| e.into_error())?.sync_all()?;
        std::fs::rename(tmp, &self.path)?;
        self.lines = log.len();
        Ok(())
    }

    /// この読みで選んだことのある語。最後に選んだものから。
    pub fn chosen(&self, reading: &str) -> Vec<&Item> {
        let mut v: Vec<&Item> = self.by.get(reading).into_iter().flatten().map(|&i| &self.items[i as usize]).filter(|x| x.chosen > 0).collect();
        v.sort_by_key(|x| std::cmp::Reverse(x.chosen));
        v
    }

    /// その語を最後に選んだ順番。選んだことがなければ 0。
    pub fn when(&self, reading: &str, text: &str) -> u64 {
        self.by.get(reading).into_iter().flatten().map(|&i| &self.items[i as usize]).find(|x| x.text == text).map_or(0, |x| x.chosen)
    }

    /// 変換に混ぜるのは、選び直したものだけ。何もせず確定したものまで強めると、誤変換が固まる。
    pub fn prefixes(&self, r: &[char], mut f: impl FnMut(usize, u32, &Item)) {
        if self.by.is_empty() { return; }
        let mut s = String::new();
        for (i, &c) in r.iter().take(self.longest).enumerate() {
            s.push(c);
            if let Some(ids) = self.by.get(&s) { for &id in ids { let x = &self.items[id as usize]; if x.picked > 0 || x.user.is_some() { f(i + 1, id, x); } } }
        }
    }

    // ---- 登録した単語。user.tsv に 1 行 = 読み、表記、種類(n 名詞 / s 「する」が付く) ----

    fn user_path(&self) -> std::path::PathBuf { Path::new(&self.path).with_file_name("user.tsv") }

    pub fn words(&self) -> Vec<(String, String, char)> {
        read(&self.user_path()).lines().filter_map(|l| {
            let f: Vec<&str> = l.split('\t').collect();
            if f.len() == 3 && !f[0].is_empty() && !f[1].is_empty() { Some((f[0].to_string(), f[1].to_string(), if f[2] == "s" { 's' } else { 'n' })) } else { None }
        }).collect()
    }

    /// 足すか、同じ語があれば種類を替える。kind が None なら消す。
    pub fn word(&mut self, reading: &str, text: &str, kind: Option<char>) -> std::io::Result<()> {
        let mut v = self.words();
        let at = v.iter().position(|x| x.0 == reading && x.1 == text);
        match (at, kind) {
            (Some(i), Some(k)) => v[i].2 = k,
            (None, Some(k)) => v.push((reading.into(), text.into(), k)),
            (Some(i), None) => { v.remove(i); }
            (None, None) => return Ok(()),
        }
        let s: String = v.iter().map(|x| format!("{}\t{}\t{}\n", x.0, x.1, x.2)).collect();
        replace(&self.user_path(), &s)?;
        self.reload();
        Ok(())
    }

    /// 覚えた言葉を 1 つ、None なら全部忘れる。登録した単語は残る。
    pub fn forget(&mut self, one: Option<(&str, &str)>) -> std::io::Result<()> {
        let old = read(Path::new(&self.path));
        let s: String = old.lines().filter(|l| match one {
            Some((r, t)) => { let mut f = l.split('\t'); !(f.next() == Some(r) && f.next() == Some(t)) }
            None => false,
        }).map(|l| format!("{l}\n")).collect();
        replace(Path::new(&self.path), &s)?;
        self.reload();
        Ok(())
    }

    fn reload(&mut self) { *self = Learn::open(&self.path.clone(), self.noun, self.verbal); }

    /// 覚えた言葉を、新しく使ったものから。
    pub fn learned(&self) -> Vec<&Item> {
        let mut v: Vec<&Item> = self.items.iter().filter(|x| x.learned).collect();
        v.sort_by_key(|x| std::cmp::Reverse(x.used));
        v
    }

    /// 読みの始まりが同じ、最近使った言葉。
    pub fn recent(&self, start: &str, want: usize) -> Vec<&Item> {
        let mut v: Vec<&Item> = self.items.iter().filter(|x| x.reading.starts_with(start) && x.reading.len() > 3).collect();
        v.sort_by_key(|x| std::cmp::Reverse(x.used));
        // 読みが同じ語どうしは、最後に選んだものを先に
        for i in 0..v.len() {
            let mut best = i;
            for j in i + 1..v.len() { if v[j].reading == v[i].reading && v[j].chosen > v[best].chosen { best = j; } }
            v.swap(i, best);
            if i + 1 == want { break; }
        }
        v.truncate(want);
        v
    }

    /// 選んだことのある英単語。覚えるときの読みは、つづりを小文字にしたもの。
    pub fn english(&self, start: &str, want: usize) -> Vec<&str> {
        let mut v: Vec<&Item> = self.items.iter().filter(|x| x.chosen > 0 && x.reading.starts_with(start) && x.text.to_ascii_lowercase() == x.reading).collect();
        v.sort_by_key(|x| std::cmp::Reverse(x.chosen));
        v.truncate(want);
        v.into_iter().map(|x| x.text.as_str()).collect()
    }
}
