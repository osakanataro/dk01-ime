package lab.dk01.ime;

import java.io.*;
import java.util.*;

/**
 * 打ち直しの記録。消してから打ち直したキーを、確定したときのキーと比べ、どのキーをどう打ち間違えたかを調べる。
 * osakarukan の revision.rs に合わせてある。打った言葉は残さず、前後のキーと回数だけを持つ。変換や予測には使わない。
 */
class Slips {
    static final String[] KINDS = {"隣のキー", "離れたキー", "余分なキー", "打ち忘れ", "順番の逆"};
    private static final int MAX = 1000, MAX_DRAFTS = 16;

    static class Slip {
        final String before, typed, meant;        // 直前のキー(先頭なら空)、打ったキー(打ち忘れなら空)、打ち直したキー(余分なら空)
        int count = 1;
        long last;
        boolean likely;                           // くり返し同じように直していて、同じ打ち方の半分より多い
        private int at;
        Slip(String b, String t, String m) { before = b; typed = t; meant = m; }
        String id() { return before + "\t" + typed + "\t" + meant; }
        int kind() {
            if (meant.length() == 0) return 2;
            if (typed.length() == 0) return 3;
            if (typed.length() > 1) return 4;
            return beside(typed.charAt(0), meant.charAt(0)) ? 0 : 1;
        }
    }

    // ---- 比べる ----

    private final List<String> drafts = new ArrayList<String>();   // 1 回の入力で、消し始めたときのキー

    void draft(String keys) {
        // 続けて消している間は、最初の形だけを残す
        if (!drafts.isEmpty() && drafts.get(drafts.size() - 1).startsWith(keys)) return;
        if (drafts.size() < MAX_DRAFTS) drafts.add(keys);
    }

    void drop() { drafts.clear(); }
    List<String> keep() { return new ArrayList<String>(drafts); }
    void restore(List<String> l) { drafts.addAll(l); }

    /** 確定したキーと比べる。同じ間違いは 1 回と数える。 */
    List<Slip> take(String done) {
        List<Slip> out = new ArrayList<Slip>();
        Set<String> seen = new HashSet<String>();
        for (String d : drafts) {
            Slip s = slip(d, done);
            if (s != null && seen.add(s.at + "\t" + s.id())) out.add(s);
        }
        drafts.clear();
        return out;
    }

    private static boolean romaji(String s) {
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (!(c >= 'a' && c <= 'z' || c == '-')) return false; }
        return true;
    }

    /** old の t 文字を now の m 文字に直したと考えると、残りが合うか。 */
    private static boolean fits(String old, String now, int t, int m) { return old.length() >= t && now.length() >= m && now.substring(m).startsWith(old.substring(t)); }

    /** 違いが 1 か所なら、その打ち間違い。draft は途中で消し始めたものなので、done の初めの部分と比べる。 */
    static Slip slip(String draft, String done) {
        if (!romaji(draft) || !romaji(done)) return null;
        int same = 0;
        while (same < draft.length() && same < done.length() && draft.charAt(same) == done.charAt(same)) same++;
        String old = draft.substring(same), now = done.substring(same);
        if (old.length() == 0) return null;
        char a = old.charAt(0);
        int t, m;
        if (old.length() > 1 && now.length() > 1 && old.charAt(0) == now.charAt(1) && old.charAt(1) == now.charAt(0) && fits(old, now, 2, 2)) { t = 2; m = 2; }
        else if (same > 0 && draft.charAt(same - 1) == a && fits(old, now, 1, 0)) { t = 1; m = 0; }
        else if (now.length() > 0 && beside(a, now.charAt(0)) && fits(old, now, 1, 1)) { t = 1; m = 1; }
        else if (fits(old, now, 0, 1)) { t = 0; m = 1; }
        else if (fits(old, now, 1, 1)) { t = 1; m = 1; }
        else if (fits(old, now, 1, 0)) { t = 1; m = 0; }
        else return null;
        // 変わっていないキーが少なければ、別の言葉に変えたのか区別できない
        if (same + old.length() - t < 2) return null;
        Slip s = new Slip(draft.substring(Math.max(0, same - 1), same), old.substring(0, t), now.substring(0, m));
        s.at = same;
        return s;
    }

    private static final String[] ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final float[] SHIFT = {0, 0.25f, 0.75f};

    static boolean beside(char a, char b) {
        if (a == b) return false;
        float ax = 0, bx = 0;
        int ay = -1, by = -1;
        for (int y = 0; y < 3; y++) {
            int i = ROWS[y].indexOf(a), k = ROWS[y].indexOf(b);
            if (i >= 0) { ax = i + SHIFT[y]; ay = y; }
            if (k >= 0) { bx = k + SHIFT[y]; by = y; }
        }
        return ay >= 0 && by >= 0 && (ax - bx) * (ax - bx) + (ay - by) * (ay - by) <= 1.3f;
    }

    // ---- しまう。変換役と同じ裏の仕事から呼ぶ ----

    private static final Object LOCK = new Object();

    /** 多い順、新しい順。 */
    static List<Slip> load(File f) throws IOException {
        List<Slip> l = new ArrayList<Slip>();
        synchronized (LOCK) {
            if (!f.exists()) return l;
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"), 8192);
            try {
                for (String s; (s = r.readLine()) != null; ) {
                    String[] x = s.split("\t", -1);
                    if (x.length != 5 || !romaji(x[0] + x[1] + x[2])) continue;      // 壊れた行は捨てる
                    try {
                        Slip p = new Slip(x[0], x[1], x[2]);
                        p.count = Integer.parseInt(x[3]);
                        p.last = Long.parseLong(x[4]);
                        if (p.count > 0 && x[1].length() + x[2].length() > 0) l.add(p);
                    } catch (NumberFormatException e) { /* 同上 */ }
                }
            } finally { r.close(); }
        }
        Map<String, Integer> same = new HashMap<String, Integer>();
        for (Slip s : l) { String k = s.before + "\t" + s.typed; Integer n = same.get(k); same.put(k, (n == null ? 0 : n) + s.count); }
        for (Slip s : l) s.likely = s.count >= 2 && s.count * 2 > same.get(s.before + "\t" + s.typed);
        Collections.sort(l, new Comparator<Slip>() { public int compare(Slip a, Slip b) {
            if (a.count != b.count) return a.count > b.count ? -1 : 1;
            if (a.last != b.last) return a.last > b.last ? -1 : 1;
            return a.id().compareTo(b.id());
        } });
        return l;
    }

    static void add(File f, List<Slip> found, long now) throws IOException {
        if (found.isEmpty()) return;
        synchronized (LOCK) {
            List<Slip> l = load(f);
            next: for (Slip s : found) {
                for (Slip o : l) if (o.id().equals(s.id())) { o.count++; o.last = now; continue next; }
                s.count = 1;
                s.last = now;
                l.add(s);
            }
            if (l.size() > MAX) {       // 古いものから忘れる
                Collections.sort(l, new Comparator<Slip>() { public int compare(Slip a, Slip b) { return a.last != b.last ? (a.last > b.last ? -1 : 1) : a.count != b.count ? (a.count > b.count ? -1 : 1) : 0; } });
                l = l.subList(0, MAX);
            }
            StringBuilder b = new StringBuilder();
            for (Slip s : l) b.append(line(s)).append('\n');
            write(f, b.toString());
        }
    }

    static boolean clear(File f) { synchronized (LOCK) { return !f.exists() || f.delete(); } }

    private static String line(Slip s) { return s.id() + "\t" + s.count + "\t" + s.last; }

    static void write(File f, String s) throws IOException {
        File part = new File(f.getPath() + ".part");
        FileOutputStream o = new FileOutputStream(part);
        try { o.write(s.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
        if (!part.renameTo(f)) throw new IOException("置き換えられない");
    }

    /** osakarukan の「記録の書き出し」と同じ形。osakarukan-cli の merge で、ほかの端末の記録とまとめられる。 */
    static String export(List<Slip> l) {
        StringBuilder b = new StringBuilder("# osakarukan-records 1\n# slip\t直前のキー\t打ったキー\t直したキー\t回数\t最後の日時（1970年からの秒）\n");
        for (Slip s : l) b.append("slip\t").append(line(s)).append('\n');
        return b.toString();
    }

    /** 「全部で12回：隣のキー 8回（66%）、…」 */
    static String summary(List<Slip> l) {
        final int[] n = new int[KINDS.length];
        int all = 0;
        for (Slip s : l) { n[s.kind()] += s.count; all += s.count; }
        if (all == 0) return "まだ記録がありません";
        List<Integer> k = new ArrayList<Integer>();
        for (int i = 0; i < n.length; i++) if (n[i] > 0) k.add(i);
        Collections.sort(k, new Comparator<Integer>() { public int compare(Integer a, Integer b) { return n[b] - n[a]; } });
        StringBuilder b = new StringBuilder("全部で" + all + "回：");
        for (int i = 0; i < k.size(); i++) b.append(i > 0 ? "、" : "").append(KINDS[k.get(i)]).append(' ').append(n[k.get(i)]).append("回（").append(n[k.get(i)] * 100 / all).append("%）");
        return b.toString();
    }
}
