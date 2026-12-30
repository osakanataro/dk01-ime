package is01.imetest;
import android.app.Activity; import android.content.Intent; import android.os.*; import android.text.*; import android.util.Log; import android.view.*; import android.view.inputmethod.*; import android.widget.*;
/** extra n: 0 ふつう 1 大文字に入れ直す 2 打ちかけの印を外す 3 パスワード */
public class Main extends Activity {
  EditText[] f = new EditText[4]; boolean busy;
  public void onCreate(Bundle b) { super.onCreate(b); LinearLayout l = new LinearLayout(this); l.setOrientation(1);
    for (int i = 0; i < 4; i++) { final int n = i; final EditText e = f[i] = new EditText(this); e.setSingleLine(i != 0); if (i == 3) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
      e.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int c, int d) {} public void onTextChanged(CharSequence s, int a, int c, int d) {}
        public void afterTextChanged(final Editable s) { if (busy) return; Log.i("imetest", n + " text=" + s.toString().replace("\n", "/"));
          if (n == 1) { String u = s.toString().toUpperCase(); if (!u.equals(s.toString())) { busy = true; e.setText(u); e.setSelection(u.length()); busy = false; Log.i("imetest", "1 text=" + u); } }
          if (n == 2) e.post(new Runnable() { public void run() { BaseInputConnection.removeComposingSpans(e.getText()); ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).updateSelection(e, e.getSelectionStart(), e.getSelectionEnd(), -1, -1); } }); } });
      e.setOnKeyListener(new View.OnKeyListener() { public boolean onKey(View v, int c, KeyEvent k) { if (c == 66 && k.getAction() == 0) Log.i("imetest", n + " ENTER to app repeat=" + k.getRepeatCount()); return false; } });
      l.addView(e); }
    setContentView(l); go(getIntent()); }
  public void onNewIntent(Intent i) { go(i); }
  void go(Intent i) { int n = i.getIntExtra("n", 0); busy = true; f[n].setText(""); busy = false; f[n].requestFocus(); Log.i("imetest", "== field " + n); }
}
