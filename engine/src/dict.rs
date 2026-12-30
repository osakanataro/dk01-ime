//! 固めた辞書(tools/pack.py)を mmap で読む。ページは必要になったときだけ載り、足りなくなれば OS が捨てられる。
use std::os::fd::AsRawFd;

extern "C" {
    fn mmap(addr: *mut u8, len: usize, prot: i32, flags: i32, fd: i32, off: i64) -> *mut u8;
}

pub struct Dict {
    chars: &'static [u16], first: &'static [u32],
    kb: &'static [u32], kd: &'static [u16], keys: &'static [u8],
    eb: &'static [u32], ed: &'static [u16], ents: &'static [u8],
    pairs: &'static [u16], rmap: &'static [u16], cmap: &'static [u16],
    conn: &'static [u8], marks: &'static [u8], pub special: &'static [u16],
    width: usize,
}

/// 辞書の 1 語。表記は使うときまで組み立てない。
#[derive(Clone, Copy)]
pub struct Word { pub lid: u16, pub rid: u16, pub cost: u16, pub at: u32 }

fn cut<T>(b: &'static [u8]) -> &'static [T] {
    // 並びは pack.py が 4 バイト境界にそろえている
    unsafe { std::slice::from_raw_parts(b.as_ptr() as *const T, b.len() / std::mem::size_of::<T>()) }
}

/// ファイルを、読むだけの形でメモリに割り当てる。len が 0 なら終わりまで。
pub fn map(path: &str, off: usize, len: usize) -> std::io::Result<&'static [u8]> {
    let f = std::fs::File::open(path)?;
    let len = if len == 0 { f.metadata()?.len() as usize - off } else { len };
    let slack = off % 4096;
    let p = unsafe { mmap(std::ptr::null_mut(), len + slack, 1, 2, f.as_raw_fd(), (off - slack) as i64) };
    if p as isize == -1 { return Err(std::io::Error::last_os_error()); }
    Ok(unsafe { std::slice::from_raw_parts(p.add(slack), len) })
}

impl Dict {
    /// off: ファイルの中で辞書が始まる位置。APK の中を直接読むために使う。
    pub fn open(path: &str, off: usize, len: usize) -> std::io::Result<Dict> {
        let b = map(path, off, len)?;
        let bad = |why: &str| Err(std::io::Error::new(std::io::ErrorKind::InvalidData, why.to_string()));
        if b.len() < 8 + 14 * 8 || &b[..4] != b"DKJ1" { return bad("辞書ではない"); }
        // 辞書は SD から写すので、途中で切れたものや細工したものかもしれない。範囲を確かめずに読む所があるので、先に確かめる
        for i in 0..14 {
            let at = |k: usize| u32::from_le_bytes(b[8 + i * 8 + k..12 + i * 8 + k].try_into().unwrap()) as usize;
            if at(0) % 4 != 0 || at(0).checked_add(at(4)).map_or(true, |end| end > b.len()) { return bad("辞書が壊れている"); }
        }
        let head: &[u32] = cut(&b[8..8 + 14 * 8]);
        let part = |i: usize| &b[head[i * 2] as usize..(head[i * 2] + head[i * 2 + 1]) as usize];
        let special: &[u16] = cut(part(13));
        if special.len() < 8 { return bad("辞書が壊れている"); }
        let width = special[1] as usize;
        let (rmap, cmap): (&[u16], &[u16]) = (cut(part(9)), cut(part(10)));
        if cmap.iter().any(|&c| c as usize >= width) || rmap.iter().any(|&r| (r as usize + 1) * width > part(11).len()) { return bad("辞書が壊れている"); }
        Ok(Dict {
            chars: cut(part(0)), first: cut(part(1)), kb: cut(part(2)), kd: cut(part(3)), keys: part(4),
            eb: cut(part(5)), ed: cut(part(6)), ents: part(7), pairs: cut(part(8)), rmap: cut(part(9)), cmap: cut(part(10)),
            conn: part(11), marks: part(12), special, width: special[1] as usize,
        })
    }

    pub fn code(&self, c: char) -> u8 {
        if (c as u32) > 0xffff { return 0; }
        let n = self.chars.iter().skip(1).position(|&x| x == 0).map_or(self.chars.len(), |i| i + 1);
        self.chars[1..n].binary_search(&(c as u16)).map_or(0, |i| i as u8 + 1)
    }

    pub fn mark(&self, id: u16) -> u8 { self.marks[id as usize] }
    pub fn row(&self, rid: u16) -> &'static [u8] { let r = self.rmap[rid as usize] as usize * self.width; &self.conn[r..r + self.width] }
    pub fn col(&self, lid: u16) -> u16 { self.cmap[lid as usize] }
    pub fn link(&self, rid: u16, lid: u16) -> i32 { self.row(rid)[self.col(lid) as usize] as i32 * 64 }

    fn kpos(&self, i: usize) -> usize { self.kb[i >> 6] as usize + self.kd[i] as usize }
    fn key(&self, i: usize) -> &'static [u8] { &self.keys[self.kpos(i)..self.kpos(i + 1)] }
    fn epos(&self, i: usize) -> usize { self.eb[i >> 6] as usize + self.ed[i] as usize }

    /// 範囲 lo..hi(深さ d まで同じ鍵)のうち、d 文字目が c のものに狭める。
    fn narrow(&self, lo: usize, hi: usize, d: usize, c: u8) -> (usize, usize) {
        let at = |i: usize| self.key(i).get(d).copied().unwrap_or(0);
        let (mut a, mut b) = (lo, hi);
        while a < b { let m = (a + b) / 2; if at(m) < c { a = m + 1 } else { b = m } }
        let start = a;
        // 狭い範囲で終わることが多いので、上端は倍々に広げて探す
        let mut step = 1;
        while a + step < hi && at(a + step) == c { step *= 2; }
        if start == hi || at(start) != c { return (start, start); }
        let (mut a, mut b) = (start + step / 2, (start + step).min(hi));
        while a < b { let m = (a + b) / 2; if at(m) <= c { a = m + 1 } else { b = m } }
        (start, a)
    }

    /// 先頭が s と一致する鍵を、短いほうから渡す。
    pub fn prefixes(&self, s: &[u8], mut f: impl FnMut(usize, usize)) {
        if s.is_empty() || s[0] == 0 { return; }
        let (mut lo, mut hi) = (self.first[s[0] as usize] as usize, self.first[s[0] as usize + 1] as usize);
        let mut d = 1;
        while lo < hi {
            if self.kpos(lo + 1) - self.kpos(lo) == d { f(d, lo); lo += 1; }
            if d == s.len() || s[d] == 0 { break; }
            (lo, hi) = self.narrow(lo, hi, d, s[d]);
            d += 1;
        }
    }

    /// s で始まる鍵の範囲。
    pub fn range(&self, s: &[u8]) -> (usize, usize) {
        if s.is_empty() || s.contains(&0) { return (0, 0); }
        let (mut lo, mut hi) = (self.first[s[0] as usize] as usize, self.first[s[0] as usize + 1] as usize);
        for d in 1..s.len() { if lo < hi { (lo, hi) = self.narrow(lo, hi, d, s[d]); } }
        (lo, hi)
    }

    pub fn words(&self, key: usize, mut f: impl FnMut(Word)) {
        let (mut p, end) = (self.epos(key), self.epos(key + 1));
        let e = self.ents;
        while p < end {
            let pair = (e[p] as usize | (e[p + 1] as usize) << 8) * 2;
            let h = e[p + 4];
            f(Word { lid: self.pairs[pair], rid: self.pairs[pair + 1], cost: e[p + 2] as u16 | (e[p + 3] as u16) << 8, at: p as u32 });
            p += 5;
            if h >> 6 == 2 {
                let mut n = (h & 7) as usize;
                if n == 7 { n = e[p] as usize; p += 1; }
                p += n * 2;
            }
        }
    }

    pub fn reading(&self, key: usize) -> String { self.key(key).iter().map(|&c| char::from_u32(self.chars[c as usize] as u32).unwrap_or('?')).collect() }

    pub fn surface(&self, at: u32, reading: &[char], out: &mut String) {
        let mut p = at as usize + 4;
        let h = self.ents[p];
        p += 1;
        match h >> 6 {
            0 => out.extend(reading),
            1 => out.extend(reading.iter().map(|&c| kata(c))),
            _ => {
                let mut n = (h & 7) as usize;
                if n == 7 { n = self.ents[p] as usize; p += 1; }
                for i in 0..n { out.push(char::from_u32(self.ents[p + i * 2] as u32 | (self.ents[p + i * 2 + 1] as u32) << 8).unwrap_or('?')); }
                out.extend(&reading[reading.len() - (h >> 3 & 7) as usize..]);
            }
        }
    }
}

pub fn kata(c: char) -> char { if ('ぁ'..='ゖ').contains(&c) { char::from_u32(c as u32 + 0x60).unwrap() } else { c } }
