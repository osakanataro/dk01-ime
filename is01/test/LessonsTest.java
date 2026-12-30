package lab.dk01.ime;

import java.util.*;

/** PC で動かす。区切り直した所の取り出し方を確かめる。 */
public class LessonsTest {
    static List<Engine.Segment> segs(String... rt) {
        List<Engine.Segment> l = new ArrayList<Engine.Segment>();
        for (int i = 0; i < rt.length; i += 2) {
            Engine.Segment s = new Engine.Segment();
            s.reading = rt[i];
            s.cands.add(new Engine.Cand(rt[i + 1], rt[i], rt[i + 1].equals("☆") ? 0 : 7, 7));
            l.add(s);
        }
        return l;
    }
    static void check(String want, List<Engine.Segment> was, List<Engine.Segment> now) {
        Set<Integer> in = new TreeSet<Integer>();
        StringBuilder s = new StringBuilder();
        for (Lessons.Joined x : Lessons.of(was, now, in)) s.append(x.reading + "=" + x.text + "(" + x.last.text + ") ");
        String got = s.toString() + in;
        if (!got.equals(want)) throw new AssertionError("want " + want + " got " + got);
    }
    public static void main(String[] a) {
        List<Engine.Segment> was = segs("この", "この", "ざんかだいを", "残花台を", "とく", "解く");
        check("ざんかだいを=残課題を(課題を) [1, 2]", was, segs("この", "この", "ざん", "残", "かだいを", "課題を", "とく", "説く"));
        check("[]", was, was);                                                                          // 変えていない
        check("[]", was, segs("この", "この", "ざん", "残", "かだいを", "花台を", "とく", "解く"));      // 表記が同じ
        check("[1, 2]", was, segs("この", "この", "ざん", "zan", "かだいを", "課題を", "とく", "解く"));   // 英数字は読みと結び付かない
        check("[1, 2]", was, segs("この", "この", "ざん", "☆", "かだいを", "課題を", "とく", "解く"));
        check("きょうは=今日は(今日は) [0]", segs("き", "木", "ょうは", "ょうは"), segs("きょうは", "今日は"));   // まとめた場合
        check("あいうえ=愛飢え(飢え) [0, 1]", segs("あい", "愛", "うえ", "上"), segs("あ", "愛", "いうえ", "飢え"));
        System.out.println("Lessons: ok");
    }
}
