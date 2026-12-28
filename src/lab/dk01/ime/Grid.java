package lab.dk01.ime;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

/** 記号と顔文字を選ぶ大きな一覧。上に組の見出し、下に操作の説明。 */
class Grid extends View {
    interface Pick { void chosen(String s, boolean close); }
    private static final int HEAD = 40, ROW = 58, ROWS = 4, FOOT = 30, SIDE = 84;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Signs signs;
    private final Pick pick;
    private final int[] last = new int[Signs.KINDS.length];
    private int tab, at, top;
    private boolean head;                    // 見出しの行にいる。←→ で組を選ぶ
    private float downX, downY; private int downTop; private boolean slid;

    Grid(Context c, Signs s, Pick k) { super(c); signs = s; pick = k; tab = 1; }

    void open() { head = false; if (items().isEmpty()) tab = 1; if (tab == 0) { at = 0; top = 0; } show(); }

    private Signs.Tab now() { return signs.tabs.get(tab); }
    private List<String> items() { return now().items; }
    /** 顔文字は 3 列、ほかは 10 列。最近使ったものに顔文字が混ざっていれば 5 列。 */
    private int cols() {
        if (now().kind == Signs.FACE) return 3;
        if (tab == 0) for (String s : items()) if (s.length() > 2 && !signs.emoji(s)) return 5;
        return 10;
    }
    private int rows() { return (items().size() + cols() - 1) / cols(); }

    /** 次(前)の種類へ。種類ごとに、最後に見ていた組へ戻る。 */
    void next(int by) {
        last[now().kind] = tab;
        int k = now().kind;
        for (int i = 0; i < last.length; i++) {
            k = (k + by + last.length) % last.length;
            if (jump(k)) return;
        }
    }
    private boolean jump(int kind) {
        int t = last[kind];
        if (t >= signs.tabs.size() || signs.tabs.get(t).kind != kind) for (t = 0; t < signs.tabs.size() && signs.tabs.get(t).kind != kind; ) t++;
        if (t >= signs.tabs.size() || signs.tabs.get(t).items.isEmpty()) return false;
        tab = t;
        at = top = 0;
        head = false;
        invalidate();
        return true;
    }

    /** 見出しの行で、となりの組へ。 */
    void turn(int by) {
        do tab = (tab + by + signs.tabs.size()) % signs.tabs.size(); while (items().isEmpty());
        at = top = 0;
        invalidate();
    }

    private void show() {
        int r = at / cols();
        if (r < top) top = r;
        if (r >= top + ROWS) top = r - ROWS + 1;
        top = Math.max(0, Math.min(top, rows() - ROWS));
        invalidate();
    }

    /** 入れて、開いたままにする。最近の組では、使ったものが先頭に移る。 */
    private void put(int i) { pick.chosen(items().get(i), false); if (tab == 0) at = 0; show(); }

    /** 扱わないキーは false。 */
    boolean key(int code) {
        if (head) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) { turn(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1); return true; }
            if (code == KeyEvent.KEYCODE_DPAD_UP) return true;
            if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_SPACE) { head = false; show(); return true; }
            head = false;
        }
        int n = items().size(), c = cols();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_RIGHT: at = (at + 1) % n; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: at = (at + n - 1) % n; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (at / c < rows() - 1) at = Math.min(n - 1, at + c); break;
            case KeyEvent.KEYCODE_DPAD_UP: if (at >= c) at -= c; else head = true; break;
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER: pick.chosen(items().get(at), true); return true;
            case KeyEvent.KEYCODE_SPACE: put(at); return true;
            default:
                if (code < KeyEvent.KEYCODE_0 || code > KeyEvent.KEYCODE_9) return false;
                int i = code == KeyEvent.KEYCODE_0 ? 9 : code - KeyEvent.KEYCODE_1, j = at / c * c + i;
                if (i < c && j < n) pick.chosen(items().get(j), true);
                return true;
        }
        show();
        return true;
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), HEAD + ROW * ROWS + FOOT); }

    private void fit(Canvas c, String s, float x, float y, float size, float wide) {
        p.setTextSize(size);
        float w = p.measureText(s);
        if (w > wide) p.setTextSize(size * wide / w);
        c.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p);
    }

    /** 見出しの右側に並べる、いまの種類の組。 */
    private int from() { int i = tab; while (i > 0 && signs.tabs.get(i - 1).kind == now().kind) i--; return i; }
    private int to() { int i = tab + 1; while (i < signs.tabs.size() && signs.tabs.get(i).kind == now().kind) i++; return i; }
    private float[] edges() {
        int a = from(), n = to() - a;
        float[] e = new float[n + 1];
        p.setTextSize(20);
        float sum = 0;
        for (int i = 0; i < n; i++) sum += p.measureText(signs.tabs.get(a + i).name);
        e[0] = SIDE * Signs.KINDS.length + 16;
        float pad = Math.min(44, Math.max(0, getWidth() - e[0] - sum) / n);
        for (int i = 0; i < n; i++) e[i + 1] = e[i] + p.measureText(signs.tabs.get(a + i).name) + pad;
        return e;
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth();
        c.drawColor(0xFF1A2129);
        p.setTextAlign(Paint.Align.CENTER);
        for (int k = 0; k < Signs.KINDS.length; k++) {
            boolean on = now().kind == k, none = k == Signs.RECENT && signs.tabs.get(0).items.isEmpty() || k == Signs.EMOJI && signs.art == null;
            p.setColor(on ? 0xFF2B6CA3 : 0xFF11161B);
            c.drawRect(k * SIDE, 0, (k + 1) * SIDE - 2, HEAD, p);
            p.setColor(on ? Color.WHITE : none ? 0xFF4A5763 : 0xFFA9B8C6);
            fit(c, Signs.KINDS[k], k * SIDE + SIDE / 2 - 1, HEAD / 2, 21, SIDE - 8);
        }
        if (now().kind != Signs.RECENT) {
            float[] e = edges();
            for (int i = from(), k = 0; i < to(); i++, k++) {
                if (i == tab) { p.setColor(head ? 0xFF4FA3E3 : 0xFF3A5A78); c.drawRect(e[k], 3, e[k + 1], HEAD - 3, p); }
                p.setColor(i == tab ? Color.WHITE : 0xFFA9B8C6);
                fit(c, signs.tabs.get(i).name, (e[k] + e[k + 1]) / 2, HEAD / 2, 20, e[k + 1] - e[k]);
            }
        }
        List<String> l = items();
        int n = cols();
        float cell = w / (float) n;
        for (int r = top; r < top + ROWS; r++) for (int k = 0; k < n; k++) {
            int i = r * n + k;
            if (i >= l.size()) break;
            float x = k * cell, y = HEAD + (r - top) * ROW;
            boolean here = i == at && !head, row = r == at / n && !head;
            if (here) { p.setColor(0xFF3F7DB5); c.drawRect(x + 2, y + 2, x + cell - 2, y + ROW - 2, p); }
            else if (row) { p.setColor(0xFF24303B); c.drawRect(x, y + 2, x + cell, y + ROW - 2, p); }
            p.setColor(here ? Color.WHITE : 0xFFE6EDF3);
            if (signs.emoji(l.get(i))) {
                float side = here ? 50 : 40;
                signs.art.draw(c, l.get(i), 0, x + cell / 2 + (row ? 8 : 0) - side / 2, y + (ROW - side) / 2, side);
            } else fit(c, l.get(i), x + cell / 2 + (row ? 8 : 0), y + ROW / 2, l.get(i).length() > 2 ? here ? 30 : 26 : here ? 46 : 34, cell - (row ? 40 : 20));
            if (row) {   // 数字キーで選べる行にだけ番号を出す
                p.setColor(here ? 0xFFD5E6F5 : 0xFFF2B84B);
                fit(c, String.valueOf((k + 1) % 10), x + 13, y + 16, 17, 20);
            }
        }
        float y = HEAD + ROW * ROWS;
        p.setColor(0xFF11161B);
        c.drawRect(0, y, w, y + FOOT, p);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(0xFF8FA1B2);
        fit(c, head ? "←→ 組を選ぶ　↓ 一覧へ　戻る 閉じる" : "ENTER・数字 入れる　空白 続けて入れる　絵・記号 種類を替える　一番上で↑ 組を選ぶ　戻る 閉じる", 14, y + FOOT / 2, 18, w - 120);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(0xFFF2B84B);
        fit(c, (at + 1) + "/" + l.size(), w - 12, y + FOOT / 2, 18, 90);
    }

    /** 触れば入る(閉じない)。上下になぞると送る。 */
    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getAction() == MotionEvent.ACTION_DOWN) { head = false; downX = x; downY = y; downTop = top; slid = false; }
        else if (e.getAction() == MotionEvent.ACTION_MOVE) {
            if (Math.abs(y - downY) > 24) slid = true;
            if (slid && downY > HEAD) { top = Math.max(0, Math.min(downTop + Math.round((downY - y) / ROW), rows() - ROWS)); invalidate(); }
        } else if (e.getAction() == MotionEvent.ACTION_UP && !slid) {
            if (y < HEAD) {
                last[now().kind] = tab;
                if (x < SIDE * Signs.KINDS.length) jump((int) x / SIDE);
                else if (tab > 0) { float[] g = edges(); int a = from(); for (int i = 0; i < g.length - 1; i++) if (x >= g[i] && x < g[i + 1]) { tab = a + i; at = top = 0; } }
                invalidate();
            } else if (y < HEAD + ROW * ROWS) {
                int i = (top + (int) (y - HEAD) / ROW) * cols() + (int) (x * cols() / getWidth());
                if (i < items().size()) { at = i; put(i); }
            }
        }
        return true;
    }
}
