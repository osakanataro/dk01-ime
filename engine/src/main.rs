//! DK01 用の日本語入力の変換役。標準入力の 1 行に、標準出力で答えて "." で終わる。
//!   C<TAB>読み<TAB>区切り(1,3,2 など。無くてもよい)  → S<TAB>読み<TAB>左,右,候補<TAB>…(文節ごと)
//!   P<TAB>読みの始まり                              → 読み<TAB>左,右,表記(予測、1 行に 1 つ)
//!   L<TAB>読み<TAB>表記<TAB>左<TAB>右<TAB>0か1       → 覚える(1 は選び直したもの)
mod conv;
mod dict;
mod learn;
use std::fmt::Write as _;
use std::io::{BufRead, Write};

fn predict(d: &dict::Dict, l: &learn::Learn, s: &str, out: &mut String) {
    let mut shown: Vec<String> = Vec::new();
    for x in l.recent(s, 5) {
        let _ = writeln!(out, "{}\t{},{},{}", x.reading, x.lid, x.rid, x.text);
        shown.push(x.text.clone());
    }
    let r: Vec<char> = s.chars().collect();
    if r.len() < 2 { return; }
    let codes: Vec<u8> = r.iter().map(|&c| d.code(c)).collect();
    let (lo, hi) = d.range(&codes);
    // 範囲が広すぎるときは、まだ絞れていないので出さない
    if hi - lo > 6000 { return; }
    let mut best: Vec<(i32, usize, dict::Word)> = Vec::new();
    for k in lo..hi {
        d.words(k, |w| {
            let c = w.cost as i32;
            if d.mark(w.lid) & 1 == 0 || d.mark(w.rid) & 64 == 0 || best.len() == 24 && c >= best[23].0 { return; }
            let at = best.partition_point(|b| b.0 <= c);
            best.insert(at, (c, k, w));
            best.truncate(24);
        });
    }
    let mut same = 0;
    for (_, k, w) in best {
        if shown.len() >= 9 { break; }
        let reading = d.reading(k);
        let rc: Vec<char> = reading.chars().collect();
        let mut t = String::new();
        d.surface(w.at, &rc, &mut t);
        if rc.len() == r.len() { if same == 2 || t == reading { continue; } same += 1; }   // 読みがちょうど同じ語は 2 つまで
        if shown.contains(&t) { continue; }
        let _ = writeln!(out, "{}\t{},{},{}", reading, w.lid, w.rid, t);
        shown.push(t);
    }
}

fn fail(r: std::io::Result<()>, out: &mut String) { if let Err(e) = r { let _ = writeln!(out, "E\t{e}"); } }

fn main() {
    let a: Vec<String> = std::env::args().collect();
    if a.len() < 3 { eprintln!("使い方: dkime <辞書か APK> <学習ファイル> [位置 長さ]"); std::process::exit(2); }
    let num = |i: usize| a.get(i).and_then(|s| s.parse().ok()).unwrap_or(0);
    let d = match dict::Dict::open(&a[1], num(3), num(4)) { Ok(d) => d, Err(e) => { eprintln!("辞書が開けない: {e}"); std::process::exit(1) } };
    let mut learn = learn::Learn::open(&a[2], d.special[7], d.special[2]);
    let mut conv = conv::Conv::default();
    let time = std::env::var_os("DKTIME").is_some();
    let (mut line, mut out) = (String::new(), String::new());
    let mut input = std::io::stdin().lock();
    let mut to = std::io::stdout().lock();
    loop {
        line.clear();
        if input.read_line(&mut line).unwrap_or(0) == 0 { break; }
        let t0 = std::time::Instant::now();
        out.clear();
        let f: Vec<&str> = line.trim_end_matches(['\n', '\r']).split('\t').collect();
        match f[0] {
            "C" if f.len() > 1 => {
                let r: Vec<char> = f[1].chars().take(300).collect();
                let fixed: Vec<usize> = f.get(2).map_or(Vec::new(), |s| s.split(',').filter_map(|x| x.parse().ok()).collect());
                for s in conv.convert(&d, &learn, &r, &fixed, 40) {
                    out.push_str("S\t");
                    out.extend(&r[s.from..s.to]);
                    for c in &s.cands { let _ = write!(out, "\t{},{},{}", c.lid, c.rid, c.text); }
                    out.push('\n');
                }
            }
            "P" if f.len() > 1 => predict(&d, &learn, f[1], &mut out),
            "L" if f.len() > 5 => learn.commit(f[1], f[2], f[3].parse().unwrap_or(0), f[4].parse().unwrap_or(0), f[5] == "1"),
            // 設定画面から: 登録した単語の一覧・追加・削除、覚えた言葉の一覧・忘れる・全部忘れる
            "U" => for (r, t, k) in learn.words() { let _ = writeln!(out, "{r}\t{t}\t{k}"); },
            "A" if f.len() > 3 && !f[1].is_empty() && !f[2].is_empty() => fail(learn.word(f[1], f[2], Some(if f[3] == "s" { 's' } else { 'n' })), &mut out),
            "D" if f.len() > 2 => fail(learn.word(f[1], f[2], None), &mut out),
            "H" => for x in learn.learned() { let _ = writeln!(out, "{}\t{}", x.reading, x.text); },
            "F" if f.len() > 2 => fail(learn.forget(Some((f[1], f[2]))), &mut out),
            "X" => fail(learn.forget(None), &mut out),
            _ => {}
        }
        if time { let _ = writeln!(out, "T\t{}", t0.elapsed().as_micros()); }
        out.push_str(".\n");
        if to.write_all(out.as_bytes()).and_then(|_| to.flush()).is_err() { break; }
    }
}
