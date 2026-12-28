package lab.dk01.ime;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

/** 画面の下に出す 1 行。左端に今の入力の種類、その右に候補。 */
class Bar extends View {
    interface Tap { void picked(int i); }
    static final int HIGH = 44;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Tap tap;
    private List<String> items = new ArrayList<String>();
    private int at = -1;
    private String mode = "あ", note = "";
    private boolean numbers;
    int first, last;   // いま見えている範囲
    private final ArrayList<Integer> edges = new ArrayList<Integer>();

    private final Signs signs;

    Bar(Context c, Tap t, Signs s) { super(c); tap = t; signs = s; p.setTextSize(26); }

    void set(List<String> l, int sel, boolean num) { items = l; at = sel; numbers = num; layout(getWidth()); invalidate(); }
    void mode(String m, String n) { if (!m.equals(mode) || !n.equals(note)) { mode = m; note = n; invalidate(); } }

    private String label(int i, int from) { return numbers && i - from < 9 ? (i - from + 1) + " " : ""; }
    private boolean pic(int i) { return signs.ready && signs.emoji(items.get(i)); }
    private int wide(int i, int from) { return (int) p.measureText(label(i, from) + (pic(i) ? "" : items.get(i))) + (pic(i) ? 58 : 26); }

    /** 選んでいる候補が入るページを探す。 */
    private void layout(int w) {
        if (w <= 0) w = 960;
        first = 0;
        while (true) {
            int x = 58, i = first;
            edges.clear();
            edges.add(x);
            while (i < items.size() && i - first < 9) {
                int n = wide(i, first);
                if (x + n > w - 60 && i > first) break;
                x += n;
                edges.add(x);
                i++;
            }
            last = i;
            if (at < last || i >= items.size()) return;
            first = i;
        }
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), HIGH); }
    @Override protected void onSizeChanged(int w, int h, int a, int b) { layout(w); }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(0xFF1A2129);
        p.setColor(0xFF2B6CA3);
        c.drawRect(0, 0, 46, HIGH, p);
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(mode, 23, 31, p);
        p.setTextAlign(Paint.Align.LEFT);
        for (int i = first; i < last; i++) {
            int x = edges.get(i - first);
            if (i == at) { p.setColor(0xFF3A5A78); c.drawRect(x, 3, edges.get(i - first + 1), HIGH - 3, p); }
            String n = label(i, first);
            p.setColor(0xFF7D8FA0);
            c.drawText(n, x + 13, 31, p);
            p.setColor(0xFFE6EDF3);
            if (pic(i)) signs.art.draw(c, items.get(i), 0, x + 13 + p.measureText(n), 6, 32);
            else c.drawText(items.get(i), x + 13 + p.measureText(n), 31, p);
        }
        String r = note.length() > 0 ? note : items.isEmpty() || at < 0 && last >= items.size() ? "" : (Math.max(0, at) + 1) + "/" + items.size();
        p.setTextSize(18);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(0xFFF2B84B);
        c.drawText(r, getWidth() - 8, 29, p);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(26);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            for (int i = first; i < last; i++) if (e.getX() >= edges.get(i - first) && e.getX() < edges.get(i - first + 1)) { tap.picked(i); break; }
        }
        return true;
    }
}
