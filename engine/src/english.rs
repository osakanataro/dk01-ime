//! 英字を打つ間の、英単語の予測。osakarukan(https://github.com/osakanataro/osakarukan)の predict.rs の考え方を移したもの。
//! 一覧は tools/english.py が作る。1 行 = 引くためのつづり(小文字)、表記(同じなら空)、コスト。つづりの順に並ぶ。
use crate::learn::Learn;

type Row = (&'static str, &'static str, i32);

/// at を含む行の始まりから 1 行読む。次の行の位置も返す。
fn row(b: &'static [u8], at: usize) -> (Row, usize) {
    let end = b[at..].iter().position(|&c| c == b'\n').map_or(b.len(), |i| at + i);
    let mut f = std::str::from_utf8(&b[at..end]).unwrap_or("").split('\t');
    let key = f.next().unwrap_or("");
    let word = f.next().filter(|s| !s.is_empty()).unwrap_or(key);
    ((key, word, f.next().and_then(|s| s.parse().ok()).unwrap_or(i32::MAX)), end + 1)
}

/// つづりが start 以上の最初の行。
fn seek(b: &'static [u8], start: &str) -> usize {
    let line = |at: usize| b[..at].iter().rposition(|&c| c == b'\n').map_or(0, |i| i + 1);
    let (mut lo, mut hi) = (0, b.len());
    while lo < hi {
        let mid = line((lo + hi) / 2);
        let ((key, ..), next) = row(b, mid);
        if key < start { lo = next.min(b.len()); } else { hi = mid; }
    }
    lo
}

/// (覚えるときのつづり, 打った文字の大文字と小文字に合わせた形)を、出す順に。
pub fn predict(b: &'static [u8], learn: &Learn, typed: &str, want: usize) -> Vec<(String, String)> {
    if typed.len() < 2 || !typed.bytes().all(|c| c.is_ascii_alphabetic() || c == b'\'') { return Vec::new(); }
    let key = typed.to_ascii_lowercase();
    let mut found: Vec<&str> = learn.english(&key, want);
    let mut hits: Vec<Row> = Vec::new();
    let mut at = seek(b, &key);
    while at < b.len() {
        let (x, next) = row(b, at);
        if !x.0.starts_with(&key) { break; }
        hits.push(x);
        at = next;
    }
    hits.sort_by_key(|x| x.2);
    // 「monday」や「dont」のように、打ったままのつづりの語がなければ、正しい形を先に出す
    let same: Vec<&str> = hits.iter().filter(|x| x.0 == key).map(|x| x.1).collect();
    if !same.contains(&key.as_str()) { found.extend(same); }
    found.extend(hits.iter().map(|x| x.1));
    let mut out: Vec<(String, String)> = Vec::new();
    for w in found {
        if out.len() == want { break; }
        let shown = with_case_of(typed, w);
        if shown != typed && out.iter().all(|x| x.1 != shown) { out.push((w.to_string(), shown)); }
    }
    out
}

/// 小文字で打ったら「Monday」は大文字のまま、「TOM」なら全部大文字にする。
fn with_case_of(typed: &str, word: &str) -> String {
    let has = |f: fn(&u8) -> bool| typed.bytes().any(|c| f(&c));
    if !has(u8::is_ascii_uppercase) { return word.into(); }
    if typed.len() > 1 && !has(u8::is_ascii_lowercase) { return word.to_ascii_uppercase(); }
    match word.get(..typed.len()) {
        Some(s) if s.eq_ignore_ascii_case(typed) => typed.to_string() + &word[typed.len()..],
        _ => word[..1].to_ascii_uppercase() + &word[1..],   // 「Dont」から「Don't」
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const LIST: &[u8] = b"don't\t\t10\ndont\tdon't\t10\nmay\t\t10\nmay\tMay\t90\nmonday\tMonday\t10\ntomato\t\t500\ntomorrow\t\t10\n";

    #[test]
    fn keeps_the_typed_case() {
        let l = Learn::default();
        for (typed, want) in [
            ("t", &[][..]), ("to", &["tomorrow", "tomato"]), ("To", &["Tomorrow", "Tomato"]), ("TOM", &["TOMORROW", "TOMATO"]),
            ("mo", &["Monday"]), ("monday", &["Monday"]), ("Monday", &[]), ("dont", &["don't"]), ("Dont", &["Don't"]), ("may", &["May"]),
            ("aa", &[]), ("zz", &[]), ("to1", &[]), ("tomorrow", &[]),
        ] {
            let got: Vec<String> = predict(LIST, &l, typed, 9).into_iter().map(|x| x.1).collect();
            assert_eq!(got, want, "{typed}");
        }
        assert!(predict(b"", &l, "to", 9).is_empty());
    }
}
