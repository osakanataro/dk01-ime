package lab.dk01.ime;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.util.*;

/** 設定画面。矢印と Enter と「戻る」だけで使える。 */
public class Setup extends Activity {
    private static final int BACK = 0xFF101418, SUB = 0xFF8A99A8, TOP = 0, WORDS = 1, LEARNED = 2, KEYS = 3, SLIPS = 4;

    private static class Row { String title, sub, key = ""; Runnable run; Row(String t, String s, Runnable r) { title = t; sub = s; run = r; } }

    private Engine engine;
    private SharedPreferences prefs;
    private final Handler ui = new Handler();
    private int page, place, turn;                  // place: 最初の画面で選んでいた行
    private List<Row> all = new ArrayList<Row>(), rows = new ArrayList<Row>();
    private TextView title, note;
    private EditText filter;
    private ListView list;
    private final BaseAdapter view = new BaseAdapter() {
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }
        @Override public boolean areAllItemsEnabled() { return page != KEYS; }
        @Override public boolean isEnabled(int i) { return true; }
        public View getView(int i, View v, ViewGroup p) {
            LinearLayout r = (LinearLayout) v;
            if (r == null) {
                r = new LinearLayout(Setup.this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(24, 12, 24, 12);
                TextView t = text(25, Color.WHITE);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                r.addView(text(20, SUB));
            }
            ((TextView) r.getChildAt(0)).setText(rows.get(i).title);
            ((TextView) r.getChildAt(1)).setText(rows.get(i).sub);
            return r;
        }
    };

    private TextView text(float px, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        t.setTextColor(color);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("settings", 0);
        engine = Engine.open(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACK);
        title = text(22, 0xFF6CB8F0);
        title.setPadding(24, 8, 24, 8);
        root.addView(title);
        filter = new EditText(this);
        filter.setSingleLine(true);
        filter.setHint("絞り込む(読みか表記)");
        filter.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24);
        filter.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int n, int m) {}
            public void onTextChanged(CharSequence s, int a, int n, int m) {}
            public void afterTextChanged(Editable e) { sift(); }
        });
        root.addView(filter);
        list = new ListView(this);
        list.setCacheColorHint(BACK);
        list.setAdapter(view);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int i, long id) { if (rows.get(i).run != null) { if (page == TOP) place = i; rows.get(i).run.run(); } }
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        note = text(18, SUB);
        note.setPadding(24, 4, 24, 5);
        note.setBackgroundColor(0xFF1A2129);
        root.addView(note);
        setContentView(root);
        go(TOP);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); place = 0; go(TOP); }
    @Override protected void onResume() { super.onResume(); Wide.on(); }
    @Override protected void onDestroy() { turn++; Engine.release(); super.onDestroy(); }
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && page != TOP) { go(TOP); return true; }
        return super.onKeyDown(code, e);
    }

    // ---- 画面の中身 ----

    private void go(int to) {
        page = to;
        filter.setText("");
        filter.setHint(to == SLIPS ? "絞り込む(キー)" : "絞り込む(読みか表記)");
        filter.setVisibility(to == WORDS || to == LEARNED || to == SLIPS ? View.VISIBLE : View.GONE);
        load(to == TOP ? place : 0);
    }

    /** 変換役に聞いてから並べる。 */
    private void load(final int select) {
        final int me = ++turn;
        engine.work.post(new Runnable() { public void run() {
            final List<String[]> w = engine.words(), h = engine.learned();
            final List<Slips.Slip> s = slips();
            ui.post(new Runnable() { public void run() { if (me == turn) fill(w, h, s, select); } });
        }});
        if (page == TOP) fill(null, null, null, select);
    }

    private List<Slips.Slip> slips() {
        try { return Slips.load(Engine.slips(this)); } catch (IOException e) { android.util.Log.w("dkime", "打ち直しの記録を読めない", e); return null; }
    }

    private void fill(List<String[]> w, List<String[]> h, List<Slips.Slip> p, int select) {
        all = new ArrayList<Row>();
        String bad = engine.state;
        if (page == TOP) {
            title.setText("DK日本語入力");
            note.setText(bad != null ? bad : "↑↓ で選んで Enter　「戻る」で閉じる");
            all.add(new Row("単語を登録する", "", new Runnable() { public void run() { edit(null, null, false); } }));
            all.add(page("登録した単語を見る・直す・消す", w == null ? "" : w.size() + " 件", WORDS));
            all.add(page("覚えた言葉を見る・忘れる", h == null ? "" : h.size() + " 件", LEARNED));
            int times = 0;
            if (p != null) for (Slips.Slip s : p) times += s.count;
            all.add(page("打ち直しの記録を見る", p == null ? "" : times + " 回", SLIPS));
            all.add(flip("予測を出す", "guess", true, "出す", "出さない"));
            all.add(flip("使った言葉を覚える", "study", true, "覚える", "覚えない"));
            all.add(flip("空白キーで入る空白", "narrow", false, "半角", "全角"));
            all.add(flip("句読点", "western", false, "，．", "、。"));
            all.add(page("キーの一覧", "", KEYS));
            all.add(new Row("登録した単語を SD カードに書き出す", "", new Runnable() { public void run() { export(); } }));
            all.add(new Row("SD カードから単語を読み込む", "", new Runnable() { public void run() { load(); } }));
            all.add(new Row("覚えた言葉をすべて忘れる", "", new Runnable() { public void run() { forgetAll(); } }));
            all.add(new Row("ほかの入力方法に切り替える", "", new Runnable() { public void run() { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker(); } }));
            all.add(new Row("このアプリのライセンス", "", new Runnable() { public void run() { license(); } }));
        } else if (page == WORDS) {
            title.setText("登録した単語" + (w == null ? "" : "　" + w.size() + " 件"));
            note.setText(bad != null ? bad : "Enter で直す・消す　「戻る」で前の画面");
            all.add(new Row("＋ 単語を登録する", "", new Runnable() { public void run() { edit(null, null, false); } }));
            if (w != null) for (int i = w.size() - 1; i >= 0; i--) {
                final String[] x = w.get(i);
                all.add(word(x, new Runnable() { public void run() { edit(x[0], x[1], x[2].equals("s")); } }, x[2].equals("s") ? "　する" : ""));
            }
        } else if (page == LEARNED) {
            title.setText("覚えた言葉" + (h == null ? "" : "　" + h.size() + " 件"));
            note.setText(bad != null ? bad : "新しく使った順　Enter で忘れる・登録する　「戻る」で前の画面");
            if (h != null) for (final String[] x : h) all.add(word(x, new Runnable() { public void run() { learned(x); } }, ""));
        } else if (page == SLIPS) {
            title.setText("打ち直しの記録　" + (p == null ? "読めませんでした" : Slips.summary(p)));
            note.setText("消して打ち直してから確定したキー。直前の 1 つも含む。変換や予測には使わない");
            all.add(new Row("SD カードに書き出す", "", new Runnable() { public void run() { exportSlips(); } }));
            all.add(new Row("記録をすべて消す", "", new Runnable() { public void run() { forgetSlips(); } }));
            java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("M/d");
            if (p != null) for (Slips.Slip s : p) {
                String a = s.before + s.typed, b = s.before + s.meant;
                Row r = new Row((a.length() == 0 ? "（なし）" : a) + " → " + (b.length() == 0 ? "（なし）" : b) + (s.likely ? "　修正の候補" : ""), Slips.KINDS[s.kind()] + "　" + s.count + " 回　" + day.format(new Date(s.last * 1000)), null);
                r.key = a + "\n" + b;
                all.add(r);
            }
        } else {
            title.setText("キーの一覧");
            note.setText("「戻る」で前の画面");
            for (String s : KEY_LIST) { int t = s.indexOf('|'); all.add(new Row(s.substring(t + 1), s.substring(0, t), null)); }
        }
        sift();
        list.setSelection(Math.min(select, Math.max(0, rows.size() - 1)));
        if (!filter.isFocused() || filter.getVisibility() != View.VISIBLE) list.requestFocus();
    }

    private static final String[] KEY_LIST = {
        "文字|あ / A を切り替える", "絵・記号|記号と顔文字の一覧。もう一度押すと次の組", "SHIFT、ALT|押して離すと次の 1 字に効く。2 回で固定、3 回で解除",
        "空白|変換、次の候補", "SHIFT+空白|打っている間: 全部カタカナ　変換中: 前の候補", "Enter|確定", "戻る、DEL|変換中: かなに戻す",
        "↓|打っている間: 予測から選ぶ　変換中: 次の候補", "1〜9|変換中: 見えている候補を選んで次の文節へ", "←→|打っている間: 途中を直す　変換中: 文節を移る",
        "SHIFT+←→|変換中: 文節を縮める / 伸ばす", "大文字|そこから小文字も英字のまま入る"};

    private Row page(String t, String s, final int to) { return new Row(t, s, new Runnable() { public void run() { go(to); } }); }

    private Row flip(String t, final String key, final boolean def, String on, String off) {
        return new Row(t, prefs.getBoolean(key, def) ? on : off, new Runnable() { public void run() {
            prefs.edit().putBoolean(key, !prefs.getBoolean(key, def)).commit();
            load(place);
        }});
    }

    private Row word(String[] x, Runnable r, String tail) {
        Row w = new Row(x[1], x[0] + tail, r);
        w.key = x[1].toLowerCase() + "\n" + x[0];
        return w;
    }

    private void sift() {
        String q = filter.getVisibility() == View.VISIBLE ? filter.getText().toString().trim().toLowerCase() : "", k = Engine.hira(q);
        if (q.length() == 0) rows = all;
        else {
            rows = new ArrayList<Row>();
            for (Row r : all) if (r.key.contains(q) || r.key.contains(k)) rows.add(r);
        }
        view.notifyDataSetChanged();
    }

    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private interface Job { String run(); }

    /** 変換役への頼みごと。終わったら知らせて、今の画面を並べ直す。 */
    private void ask(final Job j) {
        engine.work.post(new Runnable() { public void run() {
            final String s = j.run();
            ui.post(new Runnable() { public void run() { if (isFinishing()) return; say(s); load(Math.max(0, list.getSelectedItemPosition())); } });
        }});
    }

    // ---- 単語 ----

    /** reading が null なら新しく登録する。 */
    private void edit(final String reading, final String text, boolean verb) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(16, 4, 16, 4);
        final EditText r = new EditText(this), t = new EditText(this);
        r.setHint("読み(ひらがな)");
        t.setHint("表記(変換して出したい形)");
        for (EditText e : new EditText[] {r, t}) { e.setSingleLine(true); v.addView(e, new LinearLayout.LayoutParams(-1, -2)); }
        r.setText(reading == null ? "" : reading);
        t.setText(text == null ? "" : text);
        final CheckBox s = new CheckBox(this);
        s.setText("「する」が付く言葉(例: 検索する)");
        s.setChecked(verb);
        v.addView(s);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(reading == null ? "単語を登録する" : "単語を直す").setView(v)
            .setPositiveButton(reading == null ? "登録" : "保存", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {} })   // 1.6 は、null を渡すと getButton で取れない
            .setNegativeButton("やめる", null);
        if (reading != null) b.setNeutralButton("消す", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            ask(new Job() { public String run() { return engine.remove(reading, text) ? "「" + text + "」を消しました" : "消せませんでした"; } });
        }});
        final AlertDialog d = b.create();
        d.show();
        // 足りないものがあるときは、閉じずに知らせる
        d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
            final String a = clean(Engine.hira(r.getText().toString())).replace(" ", ""), c = clean(t.getText().toString());
            final boolean verb = s.isChecked();
            if (a.length() == 0) { say("読みを入れてください"); r.requestFocus(); return; }
            for (int i = 0; i < a.length(); i++) if (!(a.charAt(i) >= 'ぁ' && a.charAt(i) <= 'ゖ' || a.charAt(i) == 'ー')) { say("読みは、ひらがなで入れてください"); r.requestFocus(); return; }
            if (a.length() > 40 || c.length() > 200) { say("長すぎます"); return; }
            if (c.length() == 0) { say("表記を入れてください"); t.requestFocus(); return; }
            d.dismiss();
            ask(new Job() { public String run() {
                if (!engine.add(a, c, verb)) return "登録できませんでした";
                if (reading != null && !(a.equals(reading) && c.equals(text))) engine.remove(reading, text);
                return "「" + c + "」を" + (reading == null ? "登録しました" : "保存しました");
            }});
        }});
    }

    private static String clean(String s) { return s.replaceAll("[\\t\\r\\n]", " ").trim(); }

    private void learned(final String[] x) {
        new AlertDialog.Builder(this).setTitle(x[1] + "　" + x[0]).setItems(new String[] {"この言葉を忘れる", "単語として登録する"}, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int i) {
                if (i == 1) edit2(x);
                else ask(new Job() { public String run() { return engine.forget(x[0], x[1]) ? "「" + x[1] + "」を忘れました" : "できませんでした"; } });
            }
        }).show();
    }
    private void edit2(final String[] x) { ask(new Job() { public String run() { return engine.add(x[0], x[1], false) ? "「" + x[1] + "」を登録しました" : "登録できませんでした"; } }); }

    private void forgetAll() {
        new AlertDialog.Builder(this).setTitle("覚えた言葉をすべて忘れますか?").setMessage("打ち直しの記録も一緒に消えます。登録した単語は残ります。忘れたものは元に戻せません。")
            .setPositiveButton("忘れる", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                ask(new Job() { public String run() { return engine.forgetAll() & Slips.clear(Engine.slips(Setup.this)) ? "すべて忘れました" : "できませんでした"; } });
            }}).setNegativeButton("やめる", null).show();
    }

    private void forgetSlips() {
        new AlertDialog.Builder(this).setTitle("打ち直しの記録をすべて消しますか?").setMessage("元に戻せません。覚えた言葉と登録した単語は残ります。")
            .setPositiveButton("消す", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                ask(new Job() { public String run() { return Slips.clear(Engine.slips(Setup.this)) ? "消しました" : "消せませんでした"; } });
            }}).setNegativeButton("やめる", null).show();
    }

    /** キーの組と回数だけで、打った言葉は含まない。 */
    private void exportSlips() {
        ask(new Job() { public String run() {
            List<Slips.Slip> l = slips();
            if (l == null) return "書き出せませんでした";
            if (l.isEmpty()) return "記録がまだありません";
            String name = "osakarukan-records-" + Build.MODEL.replaceAll("[^A-Za-z0-9_-]", "_") + "-" + new java.text.SimpleDateFormat("yyyyMMdd").format(new Date()) + ".txt";
            try {
                File f = new File(file().getParentFile(), name);
                f.getParentFile().mkdirs();
                Slips.write(f, Slips.export(l));
                return "dkime/" + name + " に書き出しました";
            } catch (IOException e) { return "書き出せませんでした: " + e.getMessage(); }
        }});
    }

    /** LICENSE と NOTICE などを build.sh がつなげたもの。 */
    private void license() {
        String s;
        try {
            InputStream in = getAssets().open("licenses.txt");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try { byte[] b = new byte[8192]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); } finally { in.close(); }
            s = o.toString("UTF-8");
        } catch (IOException e) { say("読めませんでした: " + e.getMessage()); return; }
        TextView t = text(18, Color.WHITE);
        t.setPadding(16, 8, 16, 8);
        t.setText(s);
        ScrollView v = new ScrollView(this);
        v.addView(t);
        new AlertDialog.Builder(this).setTitle("ライセンス").setView(v).setPositiveButton("閉じる", null).show();
    }

    // ---- SD カード ----

    private static File file() { return new File(Environment.getExternalStorageDirectory(), "dkime/words.tsv"); }

    private void export() {
        ask(new Job() { public String run() {
            List<String[]> w = engine.words();
            if (w == null) return "書き出せませんでした";
            if (w.isEmpty()) return "登録した単語がまだありません";
            try {
                File f = file(), part = new File(f.getPath() + ".part");
                f.getParentFile().mkdirs();
                Writer o = new OutputStreamWriter(new FileOutputStream(part), "UTF-8");
                try { for (String[] x : w) o.write(x[0] + "\t" + x[1] + "\t" + (x[2].equals("s") ? "する" : "名詞") + "\n"); } finally { o.close(); }
                if (!part.renameTo(f)) throw new IOException("置き換えられない");
                return w.size() + " 件を dkime/words.tsv に書き出しました";
            } catch (IOException e) { return "書き出せませんでした: " + e.getMessage(); }
        }});
    }

    private void load() {
        ask(new Job() { public String run() {
            if (!file().isFile()) return "SD カードに dkime/words.tsv がありません";
            int n = 0, bad = 0;
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file()), "UTF-8"), 8192);
                try {
                    for (String s; (s = r.readLine()) != null; ) {
                        String[] f = s.replace("\uFEFF", "").split("\t");
                        if (s.trim().length() == 0) continue;
                        if (f.length > 1 && f[0].length() > 0 && f[1].length() > 0 && engine.add(Engine.hira(f[0]), f[1], f.length > 2 && f[2].startsWith("する"))) n++; else bad++;
                    }
                } finally { r.close(); }
            } catch (IOException e) { return "読み込めませんでした: " + e.getMessage(); }
            return n + " 件を読み込みました" + (bad > 0 ? "(読めない行 " + bad + ")" : "");
        }});
    }
}
