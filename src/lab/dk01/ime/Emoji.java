package lab.dk01.ime;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.*;
import android.util.Log;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.*;

/** 絵文字の絵。DK日本語入力の assets/emoji.jet(tools/emoji.py で作る)から、使う分だけ読む。
 *  同じものを DKメモにも置いてある(そちらは package だけ違う)。 */
class Emoji {
    private static final int VS = 0xFE0F, JOIN = 0x200D, KEEP = 100;
    private final int[] codes, at;
    private final short[] size, flag;
    private final AssetFileDescriptor file;
    private final FileChannel in;
    private final Paint soft = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final LinkedHashMap<Integer, Bitmap> seen = new LinkedHashMap<Integer, Bitmap>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Bitmap> e) { return size() > KEEP; }
    };

    /** 絵のファイルがなければ null。 */
    static Emoji open(Context c) {
        try { return new Emoji(c.getAssets().openFd("emoji.jet")); } catch (Exception e) { Log.w("dkemoji", "絵文字の絵がない", e); return null; }
    }

    private Emoji(AssetFileDescriptor f) throws IOException {
        file = f;
        in = new FileInputStream(f.getFileDescriptor()).getChannel();
        ByteBuffer b = read(0, 8);
        if (b.getInt() != 0x444B4531) throw new IOException("形式が違う");
        int n = b.getInt();
        b = read(8, n * 12);
        codes = new int[n]; at = new int[n]; size = new short[n]; flag = new short[n];
        for (int i = 0; i < n; i++) { codes[i] = b.getInt(); at[i] = b.getInt(); size[i] = b.getShort(); flag[i] = b.getShort(); }
    }

    private ByteBuffer read(int from, int len) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(len);
        long p = file.getStartOffset() + from;
        while (b.hasRemaining()) { int k = in.read(b, p + b.position()); if (k <= 0) throw new EOFException(); }
        b.flip();
        return b;
    }

    private static int code(CharSequence s, int i) {
        char a = s.charAt(i);
        if (a >= 0xD800 && a < 0xDC00 && i + 1 < s.length()) { char b = s.charAt(i + 1); if (b >= 0xDC00 && b < 0xE000) return ((a - 0xD800) << 10) + (b - 0xDC00) + 0x10000; }
        return a;
    }

    /** i から始まる絵文字の長さ(char の数)。絵文字でなければ 0。肌の色やつなぎ文字で組み合わせたものは、まとめて 1 つと数える。 */
    int length(CharSequence s, int i) {
        char a = s.charAt(i);
        if (a < 0xA9) return 0;
        int c = code(s, i), k = Arrays.binarySearch(codes, c), n = i + (c > 0xFFFF ? 2 : 1);
        if (k < 0) return 0;
        boolean vs = n < s.length() && s.charAt(n) == VS;
        if (flag[k] == 1 && !vs) return 0;
        if (vs) n++;
        if (n < s.length()) { int t = code(s, n); if (t >= 0x1F3FB && t <= 0x1F3FF) n += 2; }
        if (n + 1 < s.length() && s.charAt(n) == JOIN) { int more = length(s, n + 1); if (more > 0) n += 1 + more; }
        return n - i;
    }
    boolean is(CharSequence s) { return s.length() > 0 && length(s, 0) == s.length(); }

    /** s の終わりにある絵文字の長さ。なければ 0。 */
    int tail(CharSequence s) {
        for (int i = 0; i < s.length(); ) { int n = length(s, i); if (n > 0 && i + n == s.length()) return n; i += Math.max(1, n); }
        return 0;
    }

    void draw(Canvas c, CharSequence s, int i, float x, float y, float side) {
        int code = code(s, i);
        Bitmap b = seen.get(code);
        if (b == null) {
            int k = Arrays.binarySearch(codes, code);
            if (k < 0) return;
            try { b = BitmapFactory.decodeByteArray(read(at[k], size[k] & 0xFFFF).array(), 0, size[k] & 0xFFFF); } catch (IOException e) { return; }
            if (b == null) return;
            seen.put(code, b);
        }
        c.drawBitmap(b, null, new RectF(x, y, x + side, y + side), soft);
    }
}
