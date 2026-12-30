# miku-jtd2md-java

一太郎の JTD 文書を Markdown に変換する [Node.js 版](https://github.com/igapyon/miku-jtd2md) の Java 移植です。現在は Apache POI でルートまたは単一の文書シートにある本文ストリームを読み取り、基本的な Markdown を生成できます。CLI から Markdown、埋め込み画像と manifest、変換レポートを保存できます。対応する水平線は短い文字列で表現し、対応外の図形は診断に出します。文字枠が完全な格子を作る場合は Markdown 表として復元します。拡張形式の罫線表では、結合見出しや複数行の入力欄を復元し、罫線と列の位置から隣接する表の境界を判定します。

Java 8 互換を対象に、Maven でビルドします。ローカル作業には `workplace/` を使い、Git で管理するのは直下の `.gitkeep` のみです。

移植元と進捗は [開発メモ](docs/miku-soft-reference.md) を参照してください。

```sh
mvn package
java -jar target/miku-jtd2md-0.1.0-SNAPSHOT.jar sample.jtd --out result/sample.md --assets-dir result/images --summary-out result/summary.txt
```

既存の出力ファイルは上書きしません。本文の Markdown だけが必要な場合は `--front-matter exclude` を付けます。

`--out` と `--summary-out` にはファイル名まで指定します。標準出力に書くときは `--out` を省略してください。`--out -` はカレントディレクトリに `-` というファイルを作ります。ハイフンで始まる出力名は `--out=-result.md`、入力名は `--` の後に指定できます。

```sh
java -jar target/miku-jtd2md-0.1.0-SNAPSHOT.jar --out=-result.md -- -input.jtd
```
