package lab.dk01.ime;

import java.util.ArrayList;
import java.util.HashMap;

/** ローマ字をかなにする。打ちかけの分は rest に残る。 */
class Romaji {
    private static final HashMap<String, String> MAP = new HashMap<String, String>(700);
    private static final java.util.HashSet<String> HEADS = new java.util.HashSet<String>(300);

    private static void row(String c, String kana) {
        String[] k = kana.split(" ");
        for (int i = 0; i < 5; i++) if (!k[i].equals("-")) put(c + "aiueo".charAt(i), k[i]);
    }
    private static void put(String r, String k) {
        MAP.put(r, k);
        for (int i = 1; i < r.length(); i++) HEADS.add(r.substring(0, i));
    }
    static {
        row("", "あ い う え お"); row("k", "か き く け こ"); row("s", "さ し す せ そ"); row("t", "た ち つ て と");
        row("n", "な に ぬ ね の"); row("h", "は ひ ふ へ ほ"); row("m", "ま み む め も"); row("y", "や い ゆ いぇ よ");
        row("r", "ら り る れ ろ"); row("w", "わ うぃ う うぇ を"); row("g", "が ぎ ぐ げ ご"); row("z", "ざ じ ず ぜ ぞ");
        row("d", "だ ぢ づ で ど"); row("b", "ば び ぶ べ ぼ"); row("p", "ぱ ぴ ぷ ぺ ぽ"); row("c", "か し く せ こ");
        row("f", "ふぁ ふぃ ふ ふぇ ふぉ"); row("j", "じゃ じ じゅ じぇ じょ"); row("v", "ゔぁ ゔぃ ゔ ゔぇ ゔぉ"); row("q", "くぁ くぃ く くぇ くぉ");
        row("ky", "きゃ きぃ きゅ きぇ きょ"); row("sy", "しゃ しぃ しゅ しぇ しょ"); row("sh", "しゃ し しゅ しぇ しょ");
        row("ty", "ちゃ ちぃ ちゅ ちぇ ちょ"); row("ch", "ちゃ ち ちゅ ちぇ ちょ"); row("cy", "ちゃ ちぃ ちゅ ちぇ ちょ"); row("ts", "つぁ つぃ つ つぇ つぉ");
        row("ny", "にゃ にぃ にゅ にぇ にょ"); row("hy", "ひゃ ひぃ ひゅ ひぇ ひょ"); row("my", "みゃ みぃ みゅ みぇ みょ"); row("ry", "りゃ りぃ りゅ りぇ りょ");
        row("gy", "ぎゃ ぎぃ ぎゅ ぎぇ ぎょ"); row("zy", "じゃ じぃ じゅ じぇ じょ"); row("jy", "じゃ じぃ じゅ じぇ じょ"); row("dy", "ぢゃ ぢぃ ぢゅ ぢぇ ぢょ");
        row("by", "びゃ びぃ びゅ びぇ びょ"); row("py", "ぴゃ ぴぃ ぴゅ ぴぇ ぴょ"); row("fy", "ふゃ ふぃ ふゅ ふぇ ふょ");
        row("th", "てゃ てぃ てゅ てぇ てょ"); row("dh", "でゃ でぃ でゅ でぇ でょ"); row("tw", "とぁ とぃ とぅ とぇ とぉ"); row("dw", "どぁ どぃ どぅ どぇ どぉ");
        row("wh", "うぁ うぃ う うぇ うぉ"); row("gw", "ぐぁ ぐぃ ぐぅ ぐぇ ぐぉ"); row("kw", "くぁ くぃ くぅ くぇ くぉ");
        for (String x : new String[] {"x", "l"}) {
            row(x, "ぁ ぃ ぅ ぇ ぉ"); row(x + "y", "ゃ ぃ ゅ ぇ ょ");
            put(x + "tu", "っ"); put(x + "tsu", "っ"); put(x + "wa", "ゎ"); put(x + "ka", "ゕ"); put(x + "ke", "ゖ"); put(x + "n", "ん");
        }
        put("nn", "ん"); put("n'", "ん");
        put("z.", "…"); put("z,", "‥"); put("z/", "・"); put("z-", "～");
    }

    String rest = "";

    // 打ち直しの記録のために、text の 1 字ずつに、打ったキーを付けておく。「しょ」なら「syo」と空
    private final ArrayList<String> keys = new ArrayList<String>(), made = new ArrayList<String>();

    private void make(String kana, String typed) { for (int i = 0; i < kana.length(); i++) made.add(i == 0 ? typed : ""); }

    /** text の at に s を入れたことを覚える。type と finish が返したもの以外は、字そのものをキーとみなす。 */
    void put(int at, String s) {
        for (int i = 0; i < s.length(); i++) keys.add(at + i, i < made.size() ? made.get(i) : String.valueOf(s.charAt(i)));
        made.clear();
    }

    /** text の at の字を消す。「しょ」の「ょ」だけを消したら、残りはキーと対応しなくなる。 */
    void drop(StringBuilder text, int at) {
        int a = at, b = at + 1;
        while (a > 0 && keys.get(a).length() == 0) a--;
        while (b < keys.size() && keys.get(b).length() == 0) b++;
        if (b - a > 1) for (int i = a; i < b; i++) keys.set(i, text.substring(i, i + 1));
        keys.remove(at);
        text.deleteCharAt(at);
    }

    void clear() { rest = ""; keys.clear(); made.clear(); }

    /** 今の文字を打つのに使ったキー。 */
    String typed(int caret) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) { if (i == caret) s.append(rest); s.append(keys.get(i)); }
        return caret >= keys.size() ? s.append(rest).toString() : s.toString();
    }

    /** 1 文字を受けて、決まったかなを返す。 */
    String type(char c) {
        rest += c;
        made.clear();
        StringBuilder out = new StringBuilder();
        while (rest.length() > 0) {
            String k = MAP.get(rest);
            if (k != null) { out.append(k); make(k, rest); rest = ""; break; }
            if (HEADS.contains(rest)) break;
            char a = rest.charAt(0);
            if (rest.length() > 1 && a == 'n') { out.append('ん'); make("ん", "n"); rest = rest.substring(1); }
            else if (rest.length() > 1 && (a == rest.charAt(1) || a == 't' && rest.charAt(1) == 'c') && a >= 'a' && a <= 'z') { out.append('っ'); make("っ", String.valueOf(a)); rest = rest.substring(1); }
            else { out.append(sign(a)); make(" ", String.valueOf(a)); rest = rest.substring(1); }   // かなにならない字は、そのまま残す
        }
        return out.toString();
    }

    /**
     * caret の前の 1 字を消し、新しい caret を返す。
     * 「しょうrys」の s を消したら、かなにならずに text へ移っていた ry を打ちかけに戻す。次の a で「りゃ」になる。
     */
    int rub(StringBuilder text, int caret) {
        if (rest.length() > 0) rest = rest.substring(0, rest.length() - 1);
        else if (caret > 0) drop(text, --caret);
        if (rest.length() > 0) return caret;
        int from = caret;
        while (from > 0 && text.charAt(from - 1) >= 'a' && text.charAt(from - 1) <= 'z') from--;
        if (from > 0 && text.charAt(from - 1) >= 'A' && text.charAt(from - 1) <= 'Z') return caret;   // 「Hel」のような英単語
        while (from < caret && !HEADS.contains(text.substring(from, caret))) from++;
        rest = text.substring(from, caret);
        text.delete(from, caret);
        keys.subList(from, caret).clear();
        return from;
    }

    /** 打ちかけを閉じる。 */
    String finish() {
        String r = rest.equals("n") ? "ん" : rest;
        made.clear();
        if (r.equals("ん")) make(r, "n");
        rest = "";
        return r;
    }

    static boolean western;   // 句読点を ，． にする

    static char sign(char c) {
        if (western && (c == ',' || c == '.')) return c == ',' ? '，' : '．';
        switch (c) {
            case '-': return 'ー'; case ',': return '、'; case '.': return '。'; case '/': return '・';
            case '?': return '？'; case '!': return '！'; case '[': return '「'; case ']': return '」';
            case '(': return '（'; case ')': return '）'; case '~': return '～'; case ':': return '：'; case '{': return '『'; case '}': return '』';
            default: return c;
        }
    }
}
