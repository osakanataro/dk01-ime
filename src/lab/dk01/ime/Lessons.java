package lab.dk01.ime;

import java.util.*;

/** 区切り直して確定した所を、1 つの語として覚える。osakarukan の resized_lessons の考え方を移したもの。 */
class Lessons {
    static class Joined { String reading = "", text = ""; Engine.Cand first, last; }

    private static final int LONGEST = 30;   // これより長いものは文章とみて覚えない

    /**
     * was は区切り直す前、now は確定した文節。前と後の区切りがそろう所までを 1 つの範囲とし、文節の数と表記が変わった所を返す。
     * 「残花台」を「残|課題」に直したら「残課題」。「課題」だけを覚えると、「過大」が正しい文でも優先されてしまう。
     * inside には、範囲の中にある now の番号を入れる。
     */
    static List<Joined> of(List<Engine.Segment> was, List<Engine.Segment> now, Set<Integer> inside) {
        List<Joined> out = new ArrayList<Joined>();
        int i = 0, from = 0, a = 0, b = 0;   // a と b は、was と now で読み終えた読みの長さ
        Joined x = new Joined();
        StringBuilder old = new StringBuilder();
        int olds = 0;
        boolean words = true;
        for (int k = 0; k < now.size(); k++) {
            Engine.Cand c = now.get(k).now();
            b += now.get(k).reading.length();
            x.reading += now.get(k).reading;
            x.text += c.text;
            if (x.first == null) x.first = c;
            x.last = c;
            words &= c.left != 0 && !plain(c.text);
            while (a < b && i < was.size()) { a += was.get(i).reading.length(); old.append(was.get(i).now().text); olds++; i++; }
            if (a != b) continue;
            boolean same = olds == 1 && k == from || old.toString().equals(x.text);
            if (!same) {
                for (int n = from; n <= k; n++) inside.add(n);
                if (words && x.reading.length() <= LONGEST) out.add(x);
            }
            from = k + 1;
            x = new Joined();
            old.setLength(0);
            olds = 0;
            words = true;
        }
        return out;
    }

    /** 英数字と記号だけの表記は、読みと結び付かない。 */
    private static boolean plain(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i)) && s.charAt(i) > 0x7f || s.charAt(i) == '々') return false;
        return true;
    }
}
