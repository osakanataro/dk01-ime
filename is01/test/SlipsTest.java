package lab.dk01.ime;

import java.io.*;
import java.util.*;

/** PC で動かす。例は osakarukan の revision.rs と input/tests.rs から。引数があれば、標準入力の組を比べた結果を出す(元の実装との突き合わせ用)。 */
public class SlipsTest {
    static void same(Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) throw new AssertionError("want " + want + " got " + got); }
    static String show(Slips.Slip s) { return s == null ? "-" : s.before + ">" + s.typed + ">" + s.meant + " " + s.kind(); }
    static void slip(String a, String b, String want) { same(a + " " + b + " " + show(Slips.slip(a, b)), a + " " + b + " " + want); }

    /** キーを順に打って確定するまで。< は 1 字消す。 */
    static String type(String keys) {
        StringBuilder text = new StringBuilder(), out = new StringBuilder();
        Romaji r = new Romaji();
        Slips s = new Slips();
        int caret = 0;
        for (char c : keys.toCharArray()) {
            if (c == '<') { s.draft(r.typed(caret)); caret = r.rub(text, caret); continue; }
            if (c == '(') { String f = r.finish(); text.insert(caret, f); r.put(caret, f); caret += f.length() - 1; continue; }   // ←
            String k = c >= 'A' && c <= 'Z' ? String.valueOf(c) : r.type(c);
            text.insert(caret, k); r.put(caret, k); caret += k.length();
        }
        String f = r.finish(); text.insert(caret, f); r.put(caret, f); caret += f.length();
        for (Slips.Slip x : s.take(r.typed(caret))) out.append(show(x)).append(';');
        return out.toString();
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0) {
            BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
            StringBuilder b = new StringBuilder();
            for (String s; (s = in.readLine()) != null; ) { String[] f = s.split(" ", -1); b.append(show(Slips.slip(f[0], f[1]))).append('\n'); }
            System.out.print(b);
            return;
        }
        slip("ryouksi", "ryoukai", "k>s>a 0"); slip("tyoukai", "ryoukai", ">t>r 0"); slip("ryoukei", "ryoukai", "k>e>a 1"); slip("ryoukkai", "ryoukai", "k>k> 2");
        slip("ryukai", "ryoukai", "y>>o 3"); slip("ryokuai", "ryoukai", "o>ku>uk 4"); slip("ryoukaik", "ryoukai", "i>k> 2"); slip("ryu", "ryoukai", "y>>o 3");
        for (String s : new String[] {"ryoukai ryoukai", "ryou ryoukai", "kaigi kaisya", "s ka", "ks ka", "rei1 rei2", " ka"}) slip(s.split(" ", -1)[0], s.split(" ", -1)[1], "-");
        same(type("kaigu<gi"), "g>u>i 0;");
        same(type("kaih<gi"), "i>h>g 0;");
        same(type("jaigi<<<<kaigi"), ">j>k 0;");     // すべて消して打ち直す
        same(type("kaugi(<i"), "a>u>i 0;");          // 途中へ戻って直す
        same(type("kaigi<gi"), ""); same(type("kaigi"), ""); same(type("Kaigu<i"), "");
        same(type("shourys<a"), "y>s>a 0;");         // かなにならない子音を消したとき
        same(type("kyokk<ka"), "");                  // 同じ形に打ち直した
        same(type("syo<syo"), "");                   // 「ょ」だけを消すと、残りはキーと対応しない
        same(type("kannj<ji"), "");

        File f = File.createTempFile("slips", ".tsv"); f.delete();
        same(Slips.load(f).size(), 0);
        for (int i = 0; i < 2; i++) Slips.add(f, Arrays.asList(Slips.slip("ryouksi", "ryoukai")), 10 + i);
        Slips.add(f, Arrays.asList(Slips.slip("ryouksu", "ryoukuu"), Slips.slip("tyoukai", "ryoukai")), 12);
        List<Slips.Slip> l = Slips.load(f);
        same(l.size(), 3); same(show(l.get(0)) + l.get(0).count + l.get(0).likely + l.get(0).last, "k>s>a 02true11"); same(l.get(1).likely, false);
        same(Slips.summary(l), "全部で4回：隣のキー 3回（75%）、離れたキー 1回（25%）");
        same(Slips.export(l).split("\n")[2], "slip\tk\ts\ta\t2\t11"); same(Slips.export(l).startsWith("# osakarukan-records 1\n"), true);
        FileWriter w = new FileWriter(f, true); w.write("壊れた行\nk\tx\ty\tz\t1\n"); w.close(); same(Slips.load(f).size(), 3);
        List<Slips.Slip> many = new ArrayList<Slips.Slip>();
        for (char x = 'a'; x <= 'z'; x++) for (char y = 'a'; y <= 'z'; y++) for (char z = 'a'; z < 'd'; z++) if (y != z) many.add(new Slips.Slip("" + x, "" + y, "" + z));
        Slips.add(f, many, 20); same(Slips.load(f).size(), 1000); same(Slips.clear(f), true); same(Slips.load(f).size(), 0);
        System.out.println("Slips: ok");
    }
}
