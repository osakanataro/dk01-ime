package lab.dk01.ime;

/** PC で動かす。< は 1 字消すキー。 */
public class RomajiTest {
    static void check(String keys, String want) {
        StringBuilder text = new StringBuilder();
        Romaji r = new Romaji();
        int caret = 0;
        for (char c : keys.toCharArray()) {
            if (c == '<') caret = r.rub(text, caret);
            else { String s = r.type(c); text.insert(caret, s); r.put(caret, s); caret += s.length(); }
        }
        String got = text.substring(0, caret) + r.rest + text.substring(caret);
        if (keys.indexOf('<') < 0 && !r.typed(caret).equals(keys)) throw new AssertionError(keys + ": typed " + r.typed(caret));
        if (!got.equals(want)) throw new AssertionError(keys + ": want " + want + " got " + got);
    }
    public static void main(String[] a) {
        check("shourya", "しょうりゃ");
        check("shourys<a", "しょうりゃ");
        check("shourys<", "しょうry");
        check("shourys<<i", "しょうり");
        check("shourys<<<", "しょう");
        check("shourys<<<<", "しょ");
        check("shourysa<<a", "しょうら");   // さ、y と消して r に続ける
        check("shourysh<<a", "しょうりゃ");
        check("rys<a", "りゃ");
        check("kys<<<<", "");
        check("tsk<u", "つ");
        check("kas<a", "かあ");
        check("kan<<k", "k");
        check("kitts<e", "きって");
        check("kak<<i", "い");
        check("", "");
        check("<", "");
        System.out.println("Romaji: ok");
    }
}
