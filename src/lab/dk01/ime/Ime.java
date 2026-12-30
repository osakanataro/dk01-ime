package lab.dk01.ime;

import android.inputmethodservice.InputMethodService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.LinearLayout;
import java.util.*;

/** 物理キーボード専用の日本語入力。画面のキーは持たない。 */
public class Ime extends InputMethodService implements Bar.Tap, Grid.Pick {
    private static final int HIRAGANA = 7, ALPHABET = 4;   // 端末が決めている番号
    private static final int PICT = 92, CHARSET = 93;   // 「絵・記号」と「文字」のキー

    private Engine engine;
    private Bar bar;
    private Signs signs;
    private Grid grid;
    private boolean range;                                     // 文字を範囲で選んでいる
    private final Handler ui = new Handler();
    private SharedPreferences prefs;
    private boolean guess, study, narrow;                      // 予測を出す、使った言葉を覚える、空白は半角
    private int shown = -1;                                    // ステータスバーに出している種類
    private boolean kana = true, japanese = true;   // kana: かな入力中 japanese: この入力欄で日本語を使うか

    // 打っている途中
    private final StringBuilder text = new StringBuilder();   // 決まったかな
    private final Romaji romaji = new Romaji();
    private int caret;                                        // text の中の位置。打ちかけのローマ字はここに入る
    private boolean latin;                                    // 大文字で始めた英字の続き
    // 変換中
    private List<Engine.Segment> segs;
    private int focus;
    private List<Engine.Segment> before;                      // 区切り直す前の文節。区切り直していなければ null
    // 予測
    private List<Engine.Cand> hints = new ArrayList<Engine.Cand>();
    private int hint = -1;
    private String word = "";                                 // 英字入力のとき、hints のもとになった打ちかけの英単語
    private int turn;
    private final Slips slips = new Slips();                  // 打ち直しの記録
    private String written = "";                              // アプリに入れてある、打ちかけの文字
    private String look = "";                                 // それを入れたときの見た目。同じなら入れ直さない。空なら、まだ入れていない
    private boolean doubt;                                    // 打ちかけの印を、アプリが外したかもしれない
    private boolean loose;                                    // 印を外す欄らしい。字数が変わらないと知らせが来ないので、印が付いたと分かるまで毎回確かめる
    private boolean open;                                     // 記号と顔文字の一覧を出している
    // シフトと ALT は、押して離すだけで次の 1 字に効く。2 回押すと効いたままになる
    private int shift, alt;                                   // 0 なし 1 次の 1 字 2 固定
    private boolean shiftHeld, altHeld, held;
    private final HashSet<Integer> eaten = new HashSet<Integer>();

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("settings", 0);
        engine = Engine.open(this);
        signs = new Signs(this);
        new Thread("signs") { @Override public void run() { android.os.Process.setThreadPriority(10); 
            long t = SystemClock.uptimeMillis();
            try { signs.load(Ime.this); int n = 0; for (Signs.Tab x : signs.tabs) n += x.items.size(); android.util.Log.i("dkime", "記号と絵文字 " + n + " 個、" + (SystemClock.uptimeMillis() - t) + " ms"); }
            catch (Throwable e) { android.util.Log.e("dkime", "記号の一覧が使えない", e); }   // ここで落ちると日本語入力ごと止まる
        } }.start();
        engine.work.post(new Runnable() { public void run() { ui.post(new Runnable() { public void run() { paint(); } }); } });
    }

    @Override public void onDestroy() { icon(0); Engine.release(); super.onDestroy(); }

    @Override public boolean onEvaluateInputViewShown() { return false; }
    @Override public boolean onEvaluateFullscreenMode() { return false; }
    @Override public View onCreateCandidatesView() {
        bar = new Bar(this, this, signs);
        grid = new Grid(this, signs, this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        l.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        paint();
        return l;
    }

    @Override public void onStartInput(EditorInfo e, boolean restarting) {
        super.onStartInput(e, restarting);
        range = e.initialSelStart != e.initialSelEnd;
        int kind = e.inputType & InputType.TYPE_MASK_CLASS, var = e.inputType & InputType.TYPE_MASK_VARIATION;
        japanese = kind == InputType.TYPE_CLASS_TEXT && var != InputType.TYPE_TEXT_VARIATION_PASSWORD && var != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            && var != InputType.TYPE_TEXT_VARIATION_URI && var != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        // 打つたびに文字を入れ直すアプリでは、同じ欄の入力が始め直される。打ちかけの文字が残っていれば、次のキーで続ける
        if (restarting && japanese && busy() && !range && remains()) { doubt = true; return; }
        clear();
        loose = false;
        shift = alt = 0;
        held = shiftHeld = altHeld = false;
        guess = prefs.getBoolean("guess", true);
        study = prefs.getBoolean("study", true);
        narrow = prefs.getBoolean("narrow", false);
        Romaji.western = prefs.getBoolean("western", false);
        if (!restarting) { setCandidatesViewShown(false); shown = -1; }
        paint();
    }

    @Override public void onFinishInput() { super.onFinishInput(); clear(); setCandidatesViewShown(false); icon(0); }

    /** シャープの端末が文字入力用に用意している通知。ステータスバーを開いたとき、説明と、設定画面を開くボタンが付く。0 は消す。 */
    private void icon(int type) {
        if (type == shown) return;
        shown = type;
        Intent i = new Intent("jp.co.sharp.android.intent.action.IME_CHANGED").putExtra("icon_status", type == 0 ? HIRAGANA : type).putExtra("icon_visible", type != 0);
        i.putExtra("status_intent", new Intent(this, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        sendBroadcast(i);
    }

    /** 触ってカーソルが動いたら、打ちかけの分はそのまま確定したことにする。 */
    @Override public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        range = ns != ne;
        doubt = busy() && ce < 0;   // 前の確定の知らせが遅れて届いただけのこともあるので、次のキーで確かめる
        if (ce >= 0) loose = false;
        if (busy() && ce >= 0 && (ns != ce || ne != ce)) {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.finishComposingText();
            clear();
            paint();
        }
    }

    /** 打ちかけの文字が、カーソルの前に残っているか。大文字に直すアプリがあるので、大文字と小文字は区別しない。 */
    private boolean remains() {
        InputConnection ic = getCurrentInputConnection();
        CharSequence s = ic == null || written.length() == 0 ? null : ic.getTextBeforeCursor(written.length(), 0);
        return s != null && s.toString().equalsIgnoreCase(written);
    }

    /** 打ちかけの印が外れていたら、いったん消す(この後の paint で入れ直す)。そのまま続けると、同じ文字が重なる。 */
    private void recover() {
        if (doubt) loose = true;
        if (!loose) return;
        doubt = false;
        if (!busy()) return;
        InputConnection ic = getCurrentInputConnection();
        boolean ok = !range && remains();
        ic.finishComposingText();
        if (ok) { ic.deleteSurroundingText(written.length(), 0); look = ""; } else { clear(); paint(); }
    }

    private boolean typing() { return text.length() > 0 || romaji.rest.length() > 0; }
    private boolean busy() { return typing() || segs != null; }

    private void clear() {
        ui.removeCallbacks(spelling);
        text.setLength(0);
        romaji.clear();
        slips.drop();
        written = look = "";
        caret = 0;
        doubt = latin = open = false;
        segs = before = null;
        word = "";
        turn++;
        hints = new ArrayList<Engine.Cand>();
        hint = -1;
    }

    // ---- キー ----

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_SHIFT_LEFT || code == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            shiftHeld = false;
            shift = held ? 0 : (shift + 1) % 3;
            paint();
            return super.onKeyUp(code, e);
        }
        if (code == KeyEvent.KEYCODE_ALT_LEFT || code == KeyEvent.KEYCODE_ALT_RIGHT) {
            altHeld = false;
            alt = held ? 0 : (alt + 1) % 3;
            paint();
            return super.onKeyUp(code, e);
        }
        if (eaten.remove(code)) return true;
        return super.onKeyUp(code, e);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || getCurrentInputEditorInfo() == null || getCurrentInputEditorInfo().inputType == InputType.TYPE_NULL) return super.onKeyDown(code, e);
        if (code == KeyEvent.KEYCODE_SHIFT_LEFT || code == KeyEvent.KEYCODE_SHIFT_RIGHT) { if (e.getRepeatCount() == 0) { shiftHeld = true; held = false; } return super.onKeyDown(code, e); }
        if (code == KeyEvent.KEYCODE_ALT_LEFT || code == KeyEvent.KEYCODE_ALT_RIGHT) { if (e.getRepeatCount() == 0) { altHeld = true; held = false; } return super.onKeyDown(code, e); }
        held = true;
        // 確定や取り消しに使ったキーを押し続けても、繰り返しはアプリに渡さない。チャットなら送信されてしまう
        if (e.getRepeatCount() == 0) eaten.remove(code);
        else if ((code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK) && eaten.contains(code)) return true;
        recover();
        boolean done = press(code, e);
        if (busy() && look.length() == 0) paint();
        if (done) { eaten.add(code); return true; }
        return super.onKeyDown(code, e);
    }

    private boolean press(int code, KeyEvent e) {
        boolean up = shiftHeld || e.isShiftPressed() || shift > 0, sub = altHeld || e.isAltPressed() || alt > 0;
        if (code == CHARSET) { if (e.getRepeatCount() == 0) { commitAll(); kana = !kana; paint(); } return true; }
        if (code == PICT) { if (e.getRepeatCount() == 0) {
            if (open) { grid.next(up ? -1 : 1); used(); }
            else if (signs.ready) { commitAll(); open = true; used(); setCandidatesViewShown(true); if (grid != null) grid.open(); }
            paint();
        } return true; }
        if (open) {
            if (code == KeyEvent.KEYCODE_BACK) { open = false; paint(); return true; }
            if (code == KeyEvent.KEYCODE_DEL) return rub();          // 入れたものを消す
            if (grid != null && grid.key(code)) return true;
            open = false;                                             // ほかのキーは、閉じてふつうに打つ
            paint();
        }
        if (segs != null) { if (convertKey(code, up)) return true; }
        else if (typing()) { if (typeKey(code, up)) return true; }
        else if (word.length() > 0 && wordKey(code)) return true;

        if (!busy() && !letters(code)) slips.drop();     // ほかの場所での入力と比べない
        if (code == KeyEvent.KEYCODE_SPACE) {
            used();
            if (!kana || !japanese) { quiet(); return literal(" "); }
            commitAll();
            return literal(up != narrow ? " " : "　");
        }
        if (code == KeyEvent.KEYCODE_BACK) setCandidatesViewShown(false);
        if (code == KeyEvent.KEYCODE_DEL) { if (rub()) return true; if (!kana) spell(); return false; }
        if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK) { quiet(); return false; }
        int u = e.getUnicodeChar((up ? KeyEvent.META_SHIFT_ON : 0) | (sub ? KeyEvent.META_ALT_ON : 0));
        if (u <= ' ' || (u & KeyCharacterMap.COMBINING_ACCENT) != 0) return false;
        used();
        if (!kana || !japanese) { quiet(); literal(String.valueOf((char) u)); spell(); return true; }
        if (segs != null || hint >= 0) commitOn();
        letter((char) u);
        return true;
    }

    private static boolean letters(int code) { return code >= KeyEvent.KEYCODE_A && code <= KeyEvent.KEYCODE_Z || code == KeyEvent.KEYCODE_MINUS; }

    /** 1 字だけ効かせるシフトと ALT は、ここで切れる。 */
    private void used() { if (shift == 1) shift = 0; if (alt == 1) alt = 0; }

    private boolean literal(String s) { getCurrentInputConnection().commitText(s, 1); paint(); return true; }

    // ---- 英字入力のときの、英単語の予測。字はすぐ入るので、選んだら打った分と入れ替える ----

    private static boolean spelled(char c) { return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '\''; }

    /** カーソルの前にある、打ちかけの英単語。 */
    private String tail() {
        InputConnection ic = getCurrentInputConnection();
        CharSequence s = ic == null ? null : ic.getTextBeforeCursor(32, 0);
        if (s == null) return "";
        int i = s.length();
        while (i > 0 && spelled(s.charAt(i - 1))) i--;
        if (i > 0 && s.charAt(i - 1) >= '0' && s.charAt(i - 1) <= '9') return "";   // 「mp3a」のような途中からは出さない
        while (i < s.length() && s.charAt(i) == '\'') i++;                           // 引用の始まり
        return s.subSequence(i, s.length()).toString();
    }

    private void quiet() {
        ui.removeCallbacks(spelling);
        if (word.length() == 0) { if (!busy()) turn++; return; }
        turn++;
        word = "";
        hints = new ArrayList<Engine.Cand>();
        hint = -1;
        paint();
    }

    /** 打ち終わるのを少し待ってから調べる。消すキーはアプリが後で処理するので、欄の中身から読み直す。 */
    private void spell() {
        quiet();
        if (guess && japanese && !kana) ui.postDelayed(spelling, 90);
    }
    private final Runnable spelling = new Runnable() { public void run() {
        if (kana || !japanese || busy() || open || range) return;
        final String w = tail();
        final int me = turn;
        if (w.length() < 2) return;
        engine.work.post(new Runnable() { public void run() {
            final List<Engine.Cand> l = engine.english(w);
            ui.post(new Runnable() { public void run() { if (me == turn && !l.isEmpty() && !busy()) { word = w; hints = l; hint = -1; paint(); } } });
        } });
    } };

    private boolean wordKey(int code) {
        if (hint < 0) {
            // カーソルが動いた後の古い予測なら、キーはアプリに渡す
            if (code != KeyEvent.KEYCODE_DPAD_DOWN || range || !tail().equals(word)) return false;
            hint = 0;
            paint();
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_DOWN: hint = (hint + 1) % hints.size(); paint(); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: hint = Math.min(hints.size() - 1, hint + 1); paint(); return true;
            case KeyEvent.KEYCODE_DPAD_UP: hint--; paint(); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: hint = Math.max(0, hint - 1); paint(); return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_DEL: hint = -1; paint(); return true;
            case KeyEvent.KEYCODE_ENTER: spelt(""); return true;
            case KeyEvent.KEYCODE_SPACE: used(); spelt(" "); return true;
        }
        return false;
    }

    /** 選んだ英単語を、打った分と入れ替える。 */
    private void spelt(String after) {
        final Engine.Cand x = hints.get(hint);
        InputConnection ic = getCurrentInputConnection();
        boolean ok = !range && tail().equals(word);
        int n = word.length();
        quiet();
        if (!ok) return;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(n, 0);
        ic.commitText(x.text + after, 1);
        ic.endBatchEdit();
        if (study) engine.work.post(new Runnable() { public void run() { engine.learnEnglish(x); } });
    }

    private void letter(char c) {
        boolean big = c >= 'A' && c <= 'Z', small = c >= 'a' && c <= 'z';
        if (big || latin && small) { put(romaji.finish()); put(String.valueOf(c)); latin = true; }
        else {
            latin = false;
            if (c >= '0' && c <= '9') { put(romaji.finish()); put(String.valueOf(c)); }
            else put(romaji.type(c));
        }
        typed();
    }
    private void put(String s) { text.insert(caret, s); romaji.put(caret, s); caret += s.length(); }

    private void typed() {
        hint = -1;
        final int me = ++turn;
        final String start = text.toString();
        if (romaji.rest.length() == 0 || start.length() == 0) hints = new ArrayList<Engine.Cand>();
        paint();
        if (!guess || start.length() == 0 || caret != text.length()) return;
        final boolean english = latin;
        engine.work.removeCallbacks(asking);   // 待っている予測だけを取り消す。学習の書き込みは残す
        asking = new Runnable() { public void run() {
            final List<Engine.Cand> l = english ? latin(start) : engine.predict(start);
            ui.post(new Runnable() { public void run() { if (me == turn && segs == null) { hints = l; paint(); } } });
        }};
        engine.work.postDelayed(asking, 60);
    }
    private Runnable asking;

    /** 大文字から打ち始めた英字の続き。前にかながあれば、付けたまま出す。 */
    private List<Engine.Cand> latin(String start) {
        int i = start.length();
        while (i > 0 && spelled(start.charAt(i - 1))) i--;
        List<Engine.Cand> l = engine.english(start.substring(i));
        for (Engine.Cand x : l) x.text = start.substring(0, i) + x.text;
        return l;
    }

    private boolean typeKey(int code, boolean up) {
        switch (code) {
            case KeyEvent.KEYCODE_SPACE:
                used();
                if (hint >= 0 && hints.get(hint).english) { commitAll(); return literal(" "); }
                if (!ahead()) put(romaji.finish());
                turn++;
                before = null;
                if (up) { segs = engine.convert(text.toString(), String.valueOf(text.length())); all(Engine.kata(text.toString())); }
                else segs = plus(engine.convert(text.toString(), null));
                focus = 0;
                paint();
                return true;
            case KeyEvent.KEYCODE_ENTER: commitAll(); return true;
            case KeyEvent.KEYCODE_BACK:
                if (hint >= 0) { hint = -1; paint(); return true; }
                clear();
                getCurrentInputConnection().commitText("", 1);
                paint();
                setCandidatesViewShown(false);
                return true;
            case KeyEvent.KEYCODE_DEL:
                if (hint >= 0) { hint = -1; paint(); return true; }
                slips.draft(romaji.typed(caret));
                if (latin && romaji.rest.length() == 0) { if (caret > 0) romaji.drop(text, --caret); }   // 英字の続きは、ローマ字に戻さない
                else caret = romaji.rub(text, caret);
                if (!typing()) {
                    // すべて消して打ち直すこともあるので、消す前のキーは次の入力まで残す
                    List<String> kept = slips.keep();
                    clear();
                    slips.restore(kept);
                    getCurrentInputConnection().commitText("", 1);
                    paint();
                } else typed();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (!hints.isEmpty()) { hint = (hint + 1) % hints.size(); paint(); } return true;
            case KeyEvent.KEYCODE_DPAD_UP: if (hint >= 0) { hint--; paint(); } return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (hint >= 0) { hint = Math.max(0, hint - 1); paint(); return true; }
                put(romaji.finish());
                if (caret > 0) caret--;
                latin = false;
                paint();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (hint >= 0) { hint = Math.min(hints.size() - 1, hint + 1); paint(); return true; }
                put(romaji.finish());
                if (caret < text.length()) caret++;
                paint();
                return true;
        }
        return false;
    }

    /** 「ろぐいんできt」の t のように、次の語を打ち始めてから変換したか。変換には入れず、確定した後の入力に回す。 */
    private boolean ahead() { return romaji.rest.length() > 0 && !romaji.rest.equals("n") && text.length() > 0 && caret == text.length(); }

    private void all(String s) {
        Engine.Segment g = segs.get(0);
        for (int i = 0; i < g.cands.size(); i++) if (g.cands.get(i).text.equals(s)) { g.at = i; g.changed = true; }
    }

    private boolean convertKey(int code, boolean up) {
        Engine.Segment s = segs.get(focus);
        int n = s.cands.size();
        switch (code) {
            case KeyEvent.KEYCODE_SPACE: case KeyEvent.KEYCODE_DPAD_DOWN: pick((s.at + (up && code == KeyEvent.KEYCODE_SPACE ? n - 1 : 1)) % n); used(); return true;
            case KeyEvent.KEYCODE_DPAD_UP: pick((s.at + n - 1) % n); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (up) resize(-1); else if (focus > 0) focus--; used(); paint(); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (up) resize(1); else if (focus < segs.size() - 1) focus++; used(); paint(); return true;
            case KeyEvent.KEYCODE_ENTER: commitOn(); return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_DEL: segs = before = null; caret = text.length(); typed(); return true;
        }
        if (code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_9 && !up && bar != null) {
            int i = bar.first + code - KeyEvent.KEYCODE_1;
            if (i < bar.last) { pick(i); if (focus < segs.size() - 1) focus++; paint(); }
            return true;
        }
        return false;
    }

    private void pick(int i) { Engine.Segment s = segs.get(focus); s.at = i; s.changed = true; paint(); }

    /** 文節の区切りを 1 字動かす。前の文節で選んだものは残す。 */
    private void resize(int by) {
        StringBuilder f = new StringBuilder();
        for (int i = 0; i < focus; i++) f.append(segs.get(i).reading.length()).append(',');
        int from = 0;
        for (int i = 0; i < focus; i++) from += segs.get(i).reading.length();
        int len = segs.get(focus).reading.length() + by;
        if (len < 1 || from + len > text.length()) return;
        List<Engine.Segment> l = engine.convert(text.toString(), f.append(len).toString());
        if (l.size() <= focus) return;
        for (int i = 0; i < focus; i++) if (l.get(i).reading.equals(segs.get(i).reading)) l.set(i, segs.get(i));
        if (before == null) {
            // 後で候補を選び直しても変わらないように、今の表記で写しておく
            before = new ArrayList<Engine.Segment>();
            for (Engine.Segment g : segs) { Engine.Segment c = new Engine.Segment(); c.reading = g.reading; c.cands.add(g.now()); before.add(c); }
        }
        segs = l;
    }

    /** 絵文字は 2 字以上でできているので、まとめて消す。ほかはアプリに任せる。 */
    private boolean rub() {
        if (range || !signs.ready || signs.art == null) return false;
        InputConnection ic = getCurrentInputConnection();
        CharSequence s = ic.getTextBeforeCursor(24, 0);
        int n = s == null ? 0 : signs.art.tail(s);
        if (n < 2) return false;
        ic.deleteSurroundingText(n, 0);
        return true;
    }

    /** 一覧から選んだ。 */
    public void chosen(String v, boolean close) {
        if (getCurrentInputConnection() == null) return;
        if (japanese) signs.used(v);
        if (close) open = false;
        literal(v);
    }

    /** 1 文節のとき、読みの合う記号と顔文字を候補に足す。絵文字とそれ以外を 3 つずつ 6 番目から、残りは終わりに。 */
    private List<Engine.Segment> plus(List<Engine.Segment> l) {
        if (l.size() != 1) return l;
        List<Engine.Cand> c = l.get(0).cands;
        int emo = 0, sig = 0;                                      // 前のほうに出すのは、絵文字とそれ以外を 3 つずつ
        next: for (String v : signs.of(l.get(0).reading)) {
            for (Engine.Cand x : c) if (x.text.equals(v)) continue next;
            boolean e = signs.emoji(v);
            int at = Math.min(c.size(), 5 + emo + (e ? 0 : sig));
            if (e ? emo++ >= 3 : sig++ >= 3) { at = c.size(); if (e) emo--; else sig--; }
            c.add(at, new Engine.Cand(v, l.get(0).reading, 0, 0));   // 0 は学習しない印
        }
        return l;
    }

    // ---- 確定 ----

    /** 変換した所を確定し、残した子音があれば、続けて打てるようにする。 */
    private void commitOn() {
        String rest = segs != null ? romaji.rest : "";
        if (rest.length() > 0) romaji.rest = "";
        commitAll();
        if (rest.length() > 0) { romaji.rest = rest; typed(); }
    }

    /** 見えている形で確定する。 */
    private void commitAll() {
        open = false;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || !busy()) { clear(); return; }
        final List<Engine.Cand> done = new ArrayList<Engine.Cand>();
        final List<Boolean> picked = new ArrayList<Boolean>();
        final List<Lessons.Joined> joined = new ArrayList<Lessons.Joined>();
        StringBuilder s = new StringBuilder();
        if (segs != null) {
            Set<Integer> inside = new HashSet<Integer>();
            if (before != null) joined.addAll(Lessons.of(before, segs, inside));
            for (int i = 0; i < segs.size(); i++) {
                Engine.Segment g = segs.get(i);
                s.append(g.now().text);
                // 区切り直した所は、まとめて 1 つの語として覚える。分けた語は、自分で選んだものだけ
                if (g.changed || !inside.contains(i)) { done.add(g.now()); picked.add(g.changed); }
            }
            s.append(romaji.rest);
        } else if (hint >= 0) { s.append(hints.get(hint).text); done.add(hints.get(hint)); picked.add(true); }
        else { put(romaji.finish()); s.append(text); }
        final List<Slips.Slip> found = slips.take(romaji.typed(caret));
        clear();
        ic.commitText(s, 1);
        if (study && !found.isEmpty()) engine.work.post(new Runnable() { public void run() {
            try { Slips.add(Engine.slips(Ime.this), found, System.currentTimeMillis() / 1000); } catch (java.io.IOException e) { android.util.Log.w("dkime", "打ち直しを記録できない", e); }
        } });
        if (study) engine.work.post(new Runnable() { public void run() {
            for (int i = 0; i < done.size(); i++) if (done.get(i).english) engine.learnEnglish(done.get(i)); else engine.learn(done.get(i), picked.get(i));
            for (Lessons.Joined x : joined) engine.join(x);
        } });
        paint();
    }

    public void picked(int i) {
        if (getCurrentInputConnection() == null) return;
        recover();
        if (segs != null) { pick(i); if (focus < segs.size() - 1) { focus++; paint(); } }
        else if (i < hints.size()) { hint = i; if (word.length() > 0) spelt(""); else commitAll(); }
    }

    // ---- 見た目 ----

    /** 打ちかけの文字をアプリに入れる。打つたびに文字を入れ直すアプリがあるので、変わらないときは触らない。 */
    private void compose(InputConnection ic, CharSequence s, String kind) {
        String now = kind + "\t" + s;
        if (ic == null || doubt || now.equals(look)) return;
        written = s.toString();
        look = now;
        ic.setComposingText(s, 1);
    }

    private void paint() {
        InputConnection ic = getCurrentInputConnection();
        List<String> items = new ArrayList<String>();
        int at = -1;
        if (segs != null) {
            SpannableStringBuilder s = new SpannableStringBuilder();
            for (int i = 0; i < segs.size(); i++) {
                int a = s.length();
                s.append(segs.get(i).now().text);
                s.setSpan(new UnderlineSpan(), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (i == focus) {
                    s.setSpan(new BackgroundColorSpan(0xFF3A6EA5), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    s.setSpan(new ForegroundColorSpan(Color.WHITE), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            int a = s.length();
            s.append(romaji.rest);
            if (a < s.length()) s.setSpan(new UnderlineSpan(), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            compose(ic, s, "変" + focus);
            for (Engine.Cand c : segs.get(focus).cands) items.add(c.text);
            at = segs.get(focus).at;
        } else if (typing()) {
            String all = text.substring(0, caret) + romaji.rest + text.substring(caret);
            if (hint >= 0) all = hints.get(hint).text;
            SpannableString s = new SpannableString(all);
            s.setSpan(new UnderlineSpan(), 0, all.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int c = caret + romaji.rest.length();
            // 途中を直しているときは、次に入る場所の文字に色を付ける
            if (hint < 0 && c < all.length()) s.setSpan(new BackgroundColorSpan(0xFF8A6D2B), c, c + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            compose(ic, s, hint >= 0 ? "予" : "打" + caret);
            for (Engine.Cand x : hints) items.add(x.text);
            at = hint;
        } else if (word.length() > 0) {
            for (Engine.Cand x : hints) items.add(x.text);
            at = hint;
        }
        boolean ja = kana && japanese;
        if (busy() || word.length() > 0 || open || shift > 0 || alt > 0) setCandidatesViewShown(true);
        String note = engine.state != null && ja ? engine.state : shift > 0 ? (shift == 2 ? "SHIFT 固定" : "SHIFT") : alt > 0 ? (alt == 2 ? "ALT 固定" : "ALT") : "";
        if (grid != null) { grid.setVisibility(open ? View.VISIBLE : View.GONE); bar.setVisibility(open ? View.GONE : View.VISIBLE); }
        if (bar != null) { bar.set(items, at, segs != null); bar.mode(ja ? "あ" : "A", note); }
        if (getCurrentInputEditorInfo() != null && getCurrentInputEditorInfo().inputType != InputType.TYPE_NULL) icon(ja ? HIRAGANA : ALPHABET); else icon(0);
    }
}
