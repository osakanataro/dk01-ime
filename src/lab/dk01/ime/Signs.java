package lab.dk01.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.io.*;
import java.util.*;

/** 記号・絵文字・顔文字の一覧。assets の signs.txt と emoji.txt を読む。数が多いので裏のスレッドで load を呼ぶ。 */
class Signs {
    static final int RECENT = 0, SIGN = 1, EMOJI = 2, FACE = 3;
    static final String[] KINDS = {"最近", "記号", "絵文字", "顔文字"};
    static class Tab { final String name; final int kind; final List<String> items = new ArrayList<String>(); Tab(String n, int k) { name = n; kind = k; } }
    private static final int KEEP = 40;
    private static final String FACES = " 笑う 泣く 怒る 驚く・焦る あいさつ 顔ほか ";
    final List<Tab> tabs = new ArrayList<Tab>();   // 0 番は最近使ったもの
    private final HashMap<String, List<String>> words = new HashMap<String, List<String>>(4096);
    private final SharedPreferences prefs;
    volatile boolean ready;
    Emoji art;

    Signs(Context c) { prefs = c.getSharedPreferences("signs", 0); }

    void load(Context c) {
        Tab last = new Tab("最近", RECENT);
        for (String s : prefs.getString("recent", "").split("\n")) if (s.length() > 0) last.items.add(s);
        tabs.add(last);
        art = Emoji.open(c);
        List<Tab> a = read(c, "signs.txt", SIGN), faces = new ArrayList<Tab>();
        for (Tab t : a) (t.kind == FACE ? faces : tabs).add(t);
        if (art != null) tabs.addAll(read(c, "emoji.txt", EMOJI));
        tabs.addAll(faces);
        ready = tabs.size() > 1;
    }

    private List<Tab> read(Context c, String file, int kind) {
        List<Tab> out = new ArrayList<Tab>();
        try {
            // 1.6 の BufferedReader は、4 バイトの文字が読み込みの境目に来ると行を壊すことがある。全部読んでから文字にする
            InputStream in = c.getAssets().open(file);
            ByteArrayOutputStream all = new ByteArrayOutputStream(in.available() + 64);
            try { byte[] b = new byte[8192]; for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n); } finally { in.close(); }
            String src = new String(all.toByteArray(), "UTF-8");
            Tab t = null;
            int bad = 0;
            for (int p = 0, q; p < src.length(); p = q + 1) {
                q = src.indexOf('\n', p);
                if (q < 0) q = src.length();
                int x = src.indexOf('\t', p), y = src.indexOf('\t', x + 1);
                if (x < 0 || y < 0 || y > q) { bad++; continue; }
                String name = src.substring(p, x), v = new String(src.substring(x + 1, y));
                if (t == null || !t.name.equals(name)) out.add(t = new Tab(new String(name), FACES.contains(" " + name + " ") ? FACE : kind));
                t.items.add(v);
                for (int i = y + 1; i < q; ) {
                    int e = src.indexOf(' ', i);
                    if (e < 0 || e > q) e = q;
                    String w = new String(src.substring(i, e));
                    List<String> z = words.get(w);
                    if (z == null) words.put(w, z = new ArrayList<String>(1));
                    if (!z.contains(v)) z.add(v);
                    i = e + 1;
                }
            }
            if (bad > 0) Log.w("dkime", file + " の読めない行 " + bad);
        } catch (IOException e) { Log.w("dkime", file, e); }
        return out;
    }

    boolean emoji(String s) { return art != null && art.is(s); }

    /** 読みがちょうど合うもの。なければ空。 */
    List<String> of(String reading) { List<String> l = ready ? words.get(reading) : null; return l == null ? Collections.<String>emptyList() : l; }

    void used(String s) {
        List<String> l = tabs.get(0).items;
        l.remove(s);
        l.add(0, s);
        while (l.size() > KEEP) l.remove(l.size() - 1);
        StringBuilder b = new StringBuilder();
        for (String x : l) b.append(x).append('\n');
        prefs.edit().putString("recent", b.toString()).commit();
    }
}
