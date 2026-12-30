# IS01 用の作業メモ

- `main`: 作者の版そのまま。ここでは変更しない
- `is01`: IS01 用の変更

作る: `is01/build.sh` → `build/is01/DKime.apk`
入れる: `adb install -r build/is01/DKime.apk`（入れた後、開いていた入力画面は開き直す）

作者の更新を取り込む:

    git switch main && git pull --ff-only
    git switch is01 && git merge main

リポジトリに入れないもの（1つ上のフォルダにある）:

- `dkime.keystore`: 署名の鍵。なくすと上書き更新できず、学習と登録単語が消える
- `dict.bin`: 辞書（26MB）。`./dict.sh` で作り直せる

Android 1.6 は圧縮した1MB超の素材を読めないので、`resign_v1.py` は元の圧縮方式を保つ。
