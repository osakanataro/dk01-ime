# DK日本語入力

シャープ JN-DK01(2010 年、Android 1.6)の物理キーボードのための日本語入力です。通信はしません。

*A Japanese input method for the hardware keyboard of the Sharp JN-DK01 (2010, Android 1.6). The conversion engine is written from scratch in Rust and runs as a small child process; the dictionary is repacked from [Mozc](https://github.com/google/mozc). No network access. BSD 3-Clause.*

![変換しているところ](docs/convert.png)

- かな漢字変換と、使った言葉からの予測。選び直した変換を覚える
- 絵文字 1404 個、記号と顔文字 741 個
- 単語の登録、書き出しと読み込み
- 自作の変換(Rust)と Mozc の辞書 128 万語。変換は中央値 約 3 ミリ秒、メモリは約 6MB
- 正しさは、Mozc の評価文 211 で完全一致 92.4%(測り方は下)

| 絵文字 | 顔文字 |
|---|---|
| ![絵文字の一覧](docs/emoji.png) | ![顔文字の一覧](docs/kaomoji.png) |

端末には絵文字の絵が 1 つも入っていないので、絵もこのアプリが持っています。

自分用に作ったものです。JN-DK01 の 1 台でしか確かめていません。サポートの約束はできませんが、動いた・動かなかったの報告は歓迎です。

## 作る

macOS(Apple シリコン)で確かめています。要るもの:

- Rust と、`rustup target add armv7-unknown-linux-musleabi`
- JDK 17
- Android SDK の `build-tools;34.0.0` と `platforms;android-31`(場所は `ANDROID_HOME`)
- git、python3

```sh
./dict.sh    # 辞書 build/dict.bin(26MB)。Mozc の辞書だけを GitHub から取ってくる
./build.sh   # アプリ build/ime.apk
```

署名の鍵 `debug.keystore` は、初めて作るときにできます。**消さずに取っておいてください。** 違う鍵で作ると上書きで入れられず、入れ直すと覚えた言葉と登録した単語が消えます。

## 入れる

本体に 30MB ほどの空きが要ります。

```sh
adb shell mkdir /sdcard/dkime
adb push build/dict.bin /sdcard/dkime/dict.bin
adb install -r build/ime.apk
adb shell ime enable lab.dk01.ime/.Ime
adb shell ime set lab.dk01.ime/.Ime
```

入れた直後は、文字がローマ字のまま入ることがあります。ホームに戻って画面を開き直してください。

初めて使うときに辞書を SD カードから本体へ写すので、十数秒かかります。写し終われば SD カードの辞書は消してかまいません。

元の入力方法に戻すには、アプリ一覧の「DK日本語入力」→「ほかの入力方法に切り替える」。

## 使う

| 場面 | キー | 動き |
|---|---|---|
| いつでも | 文字 | あ / A の切り替え |
| | 絵・記号 | 絵文字、記号、顔文字の一覧 |
| | SHIFT、ALT | 押して離すと次の 1 字に効く。2 回で固定、3 回で解除 |
| 打っている間 | 空白 / SHIFT+空白 | 変換 / 全部カタカナ |
| | ↓ | 予測から選ぶ |
| | ←→ | 途中を直す |
| 変換中 | 空白 ↓ / ↑ | 次 / 前の候補 |
| | 1〜9 | 見えている候補を選ぶ |
| | ←→ / SHIFT+←→ | 文節を移る / 伸び縮みさせる |
| | 戻る、DEL | かなに戻す |

設定と単語の登録は、アプリ一覧の「DK日本語入力」から。キーの全部もそこで見られます。

覚えた言葉と登録した単語は、端末のアプリの中だけにあります。パスワード・数字・URL・メールアドレスの欄では変換も学習もしません。

## 知っておいてほしいこと

- IME が落ちて起き直した直後に、「すし」の s だけ英字で残ったことが 1 度あります。再現できず、原因は不明です
- 絵文字の絵が出るのは、この IME の画面の中だけです。ほかのアプリでは □ などになるはずです(入る文字は標準の絵文字)
- 入力するとき、画面の右のボタン枠と時計の横の「あ」を、シャープの端末だけの仕組みで操作します。ほかの端末でどうなるかは分かりません

## 正しさを測る

```sh
(cd engine && cargo build --release)
python3 tools/eval.py build/dict.bin build/mozc/src/data/dictionary_oss/evaluation.tsv
```

しくみ、測った値、はまった所は [NOTES.md](NOTES.md) に書いています。

## ライセンス

自作の部分は BSD 3-Clause([LICENSE](LICENSE))。辞書と記号は Mozc、絵文字の絵は Noto Emoji から作っていて、それぞれのライセンスに従います([NOTICE](NOTICE))。同じ内容をアプリの「このアプリのライセンス」でも読めます。Google とも Mozc の開発者とも関係はありません。
