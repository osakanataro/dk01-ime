# 英単語の一覧の出所

英字を打つ間の予測に使う `english.txt` は、次の 2 つから `english.sh` で作る。元のデータも、できた一覧も、リポジトリには入れない。

| | FrequencyWords | SCOWL |
|---|---|---|
| 使うもの | それぞれの語が使われた回数 | つづり、大文字の使い分け、下品な語と差別的な語の一覧 |
| 取得元 | https://github.com/hermitdave/FrequencyWords の `content/2018/en/en_50k.txt` | https://downloads.sourceforge.net/wordlist/scowl-2020.12.07.tar.gz |
| 版 | `525f9b560de45753a5ea01069454e72e9aa541c6` | 2020.12.07 |
| 条件 | CC BY-SA 4.0(作者: Hermit Dave。OpenSubtitles 2018 から数えたもの) | `SCOWL-Copyright.txt` |

`english.txt` は FrequencyWords を改変したものなので、CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/) で配布する。プログラムには組み込まず、APK の中の別のファイルにしている。

選び方と下品な語の扱いは、osakarukan (https://github.com/osakanataro/osakarukan、MIT または Apache-2.0) と同じ。
