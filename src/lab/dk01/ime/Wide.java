package lab.dk01.ime;

import android.util.Log;

/** DK01 の右のボタン枠(SoftGuide)を隠して 960 幅で使う。画面が出るたびに切へ戻されるので、毎回 onResume で呼ぶ。 */
public class Wide {
    public static void on() {
        try {
            Class.forName("jp.co.sharp.android.softguide.SoftGuideManager")
                .getMethod("setFullScreenMode", boolean.class).invoke(null, true);
        } catch (Exception e) { Log.w("dk01", "SoftGuide なし", e); }
    }
}
