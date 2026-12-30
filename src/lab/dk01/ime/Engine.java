package lab.dk01.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.StatFs;
import android.util.Log;
import java.io.*;
import java.util.*;

/** 変換役(Rust の dkime)を子プロセスとして動かし、1 行ずつやり取りする。 */
class Engine {
    static class Cand { String text, reading; int left, right; boolean english; Cand(String t, String r, int a, int b) { text = t; reading = r; left = a; right = b; } }
    static class Segment { String reading; List<Cand> cands = new ArrayList<Cand>(); int at; boolean changed; Cand now() { return cands.get(at); } }

    // 入力の本体と設定画面が、同じ変換役を使う。最後に使い終えた側が止める
    private static Engine shared;
    private static int users;
    private final HandlerThread helper = new HandlerThread("dkime");
    final Handler work;
    private static final int LONGEST = 3000;                    // 返事を待つ長さ(ミリ秒)。5 秒を超えると、OS がアプリの停止とみなす
    private final HandlerThread guard = new HandlerThread("dkguard");
    private final Handler watch;

    static synchronized Engine open(Context c) {
        if (users++ == 0) shared = new Engine(c.getApplicationContext());
        return shared;
    }
    synchronized static void release() {
        if (--users > 0) return;
        shared.helper.getLooper().quit();
        shared.guard.getLooper().quit();
        shared.close();
        shared = null;
    }

    private final Context c;
    private java.lang.Process proc;
    private BufferedReader in;
    private Writer out;
    volatile String state = "辞書を準備しています";
    private volatile boolean closed;

    private Engine(Context c) {
        this.c = c;
        helper.start();
        work = new Handler(helper.getLooper());
        guard.start();
        watch = new Handler(guard.getLooper());
        work.post(new Runnable() { public void run() { prepare(); } });
    }

    /** 続けて作り直されると、前の準備が終わらないうちに次が始まる。同じファイルを取り合わないように、1 つずつ行う。 */
    private static final Object TURN = new Object();
    private void prepare() { synchronized (TURN) { if (!closed) prepareNow(); } }

    /** 初めてのときは辞書を本体へ写す。 */
    private void prepareNow() {
        try {
            File bin = c.getFileStreamPath("dkime"), dict = c.getFileStreamPath("dict.bin");
            copy(c.getAssets().open("dkime"), bin);
            java.lang.Runtime.getRuntime().exec(new String[] {"chmod", "700", bin.getPath()}).waitFor();
            english();
            File from = new File(Environment.getExternalStorageDirectory(), "dkime/dict.bin");
            // 端末の時計は電池が切れると 1980 年に戻るので、新旧の比較は当てにならない。写した元の大きさと日時を覚えておく
            new File(dict.getPath() + ".part").delete();
            SharedPreferences memo = c.getSharedPreferences("dict", 0);
            String id = from.length() + ":" + from.lastModified();
            if (from.isFile() && (!dict.isFile() || !id.equals(memo.getString("from", "")))) {
                StatFs fs = new StatFs(c.getFilesDir().getPath());
                if ((long) fs.getAvailableBlocks() * fs.getBlockSize() < from.length() + (4 << 20)) dict.delete();   // 2 つは置けない
                copy(new FileInputStream(from), dict);
                memo.edit().putString("from", id).commit();
            }
            if (!dict.isFile()) { state = "SD カードの dkime/dict.bin がありません"; return; }
            synchronized (this) { start(); }
            // 最初の 1 回は辞書を読み込むので遅い。先に済ませる
            state = ask("C\tへんかん") == null && !slow ? "辞書を読めません。dict.bin を入れ直してください" : null;
        } catch (Exception e) { state = "変換を始められません: " + e.getMessage(); Log.w("dkime", "準備", e); }
    }

    /** 英単語の一覧を本体へ写す。無くても、英単語の予測が出ないだけで済む。 */
    private void english() {
        try {
            InputStream in = c.getAssets().open("english.txt");
            File to = c.getFileStreamPath("english.txt");
            if (to.length() == in.available()) in.close(); else copy(in, to);
        } catch (IOException e) { Log.w("dkime", "英単語の一覧が使えない", e); }
    }

    private static void copy(InputStream in, File to) throws IOException {
        File part = new File(to.getPath() + ".part");
        try {
            FileOutputStream o = new FileOutputStream(part);
            try {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                o.getFD().sync();
            } finally { o.close(); }
        } catch (IOException e) { part.delete(); throw e; } finally { in.close(); }
        if (!part.renameTo(to)) throw new IOException("置き換えられない: " + to);
    }

    private void start() throws IOException {
        stop();
        if (closed) return;
        proc = java.lang.Runtime.getRuntime().exec(new String[] {c.getFileStreamPath("dkime").getPath(), c.getFileStreamPath("dict.bin").getPath(), c.getFileStreamPath("learned.tsv").getPath()});
        in = new BufferedReader(new InputStreamReader(proc.getInputStream(), "UTF-8"), 8192);
        out = new OutputStreamWriter(proc.getOutputStream(), "UTF-8");
    }
    private void stop() { if (proc != null) { proc.destroy(); proc = null; in = null; out = null; } }
    synchronized void close() { closed = true; stop(); }

    private volatile boolean slow;   // 返事が遅いので止めた

    private synchronized List<String> ask(String line) {
        slow = false;
        for (int i = 0; i < 2 && !closed; i++) {
            Runnable kill = null;
            try {
                if (proc == null) { if (state != null) return null; start(); }
                // メモリが足りないときなどに返事が来なくても、打っているアプリごと止めない
                final java.lang.Process p = proc;
                kill = new Runnable() { public void run() { slow = true; p.destroy(); } };
                watch.postDelayed(kill, LONGEST);
                out.write(line + "\n");
                out.flush();
                List<String> r = new ArrayList<String>();
                for (String s; (s = in.readLine()) != null; ) { if (s.equals(".")) return r; r.add(s); }
            } catch (IOException e) { Log.w("dkime", "変換役が落ちた", e); } finally { if (kill != null) watch.removeCallbacks(kill); }
            stop();   // もう一度だけ起こし直す。遅いときは、次に頼まれるまで待つ
            if (slow) { Log.w("dkime", "変換役の返事が遅いので止めた"); return null; }
        }
        return null;
    }

    private static Cand cand(String s, String reading) {
        int a = s.indexOf(','), b = s.indexOf(',', a + 1);
        return new Cand(s.substring(b + 1), reading, Integer.parseInt(s.substring(0, a)), Integer.parseInt(s.substring(a + 1, b)));
    }

    /** 変換できないときは、読みのままの 1 文節を返す。 */
    List<Segment> convert(String reading, String fixed) {
        List<Segment> out = new ArrayList<Segment>();
        List<String> r = ask("C\t" + reading + (fixed == null ? "" : "\t" + fixed));
        if (r != null) for (String l : r) {
            String[] f = l.split("\t");
            Segment s = new Segment();
            s.reading = f[1];
            for (int i = 2; i < f.length; i++) s.cands.add(cand(f[i], f[1]));
            out.add(s);
        }
        // 変換できなかったときは全部、長すぎて変換役が受け取らなかったときは残りを、そのまま付ける
        int done = 0;
        for (Segment s : out) done += s.reading.length();
        if (done < reading.length()) {
            Segment s = new Segment();
            s.reading = reading.substring(done);
            s.cands.add(new Cand(s.reading, s.reading, 0, 0));
            s.cands.add(new Cand(kata(s.reading), s.reading, 0, 0));
            out.add(s);
        }
        return out;
    }

    List<Cand> predict(String start) {
        List<Cand> out = new ArrayList<Cand>();
        List<String> r = ask("P\t" + start);
        if (r != null) for (String l : r) { int t = l.indexOf('\t'); out.add(cand(l.substring(t + 1), l.substring(0, t))); }
        return out;
    }

    void learn(Cand x, boolean picked) {
        if (x.left == 0 || x.reading.length() == 0) return;
        ask("L\t" + x.reading + "\t" + x.text + "\t" + x.left + "\t" + x.right + "\t" + (picked ? 1 : 0));
    }

    /** 区切り直して確定した所を、1 つの語として覚える。 */
    void join(Lessons.Joined x) {
        ask("J\t" + x.reading + "\t" + x.text + "\t" + x.first.left + "\t" + x.last.right + "\t" + x.last.reading + "\t" + x.last.text);
    }

    /** 打ちかけの英単語の続き。reading は覚えるときのつづり、text は大文字と小文字を合わせた形。 */
    List<Cand> english(String start) {
        List<Cand> out = new ArrayList<Cand>();
        List<String> r = ask("W\t" + start);
        if (r != null) for (String l : r) { int t = l.indexOf('\t'); Cand x = cand(l.substring(t + 1), l.substring(0, t)); x.english = true; out.add(x); }
        return out;
    }

    /** 英単語は、つづりを小文字にしたものを読みとして覚える。 */
    void learnEnglish(Cand x) { ask("L\t" + x.reading.toLowerCase(Locale.US) + "\t" + x.reading + "\t" + x.left + "\t" + x.right + "\t1"); }

    // ---- 設定画面から ----

    /** 登録した単語。{読み, 表記, 種類} */
    /** 打ち直しの記録。 */
    static java.io.File slips(Context c) { return new java.io.File(c.getFilesDir(), "slips.tsv"); }

    List<String[]> words() { return rows("U", 3); }
    /** 覚えた言葉。{読み, 表記} */
    List<String[]> learned() { return rows("H", 2); }
    boolean add(String reading, String text, boolean verb) { return ok("A\t" + reading + "\t" + text + "\t" + (verb ? "s" : "n")); }
    boolean remove(String reading, String text) { return ok("D\t" + reading + "\t" + text); }
    boolean forget(String reading, String text) { return ok("F\t" + reading + "\t" + text); }
    boolean forgetAll() { return ok("X"); }

    private boolean ok(String line) {
        List<String> r = ask(line);
        if (r != null && !r.isEmpty()) Log.w("dkime", r.get(0));
        return r != null && r.isEmpty();
    }
    private List<String[]> rows(String line, int n) {
        List<String> r = ask(line);
        if (r == null) return null;
        List<String[]> out = new ArrayList<String[]>(r.size());
        for (String s : r) { String[] f = s.split("\t"); if (f.length == n) out.add(f); }
        return out;
    }

    static String hira(String s) {
        char[] a = s.toCharArray();
        for (int i = 0; i < a.length; i++) if (a[i] >= 'ァ' && a[i] <= 'ヶ') a[i] -= 0x60;
        return new String(a);
    }

    static String kata(String s) {
        char[] a = s.toCharArray();
        for (int i = 0; i < a.length; i++) if (a[i] >= 'ぁ' && a[i] <= 'ゖ') a[i] += 0x60;
        return new String(a);
    }
}
