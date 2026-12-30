# 開発メモ

[Java Straight Conversion Workflow](https://github.com/igapyon/igapyon-agent-skills/tree/devel/skills/igapyon-miku-soft-developer) を 2026-12-30 に参照しました。上流の比較基準は [miku-jtd2md の 63eb328](https://github.com/igapyon/miku-jtd2md/tree/63eb32873c610a4208cda66ff8ada59d91d95460) です。Java 側の Maven 構成は miku-docx2md-java を参照しました。

CFB の読み取りは Apache POI の POIFS が担当します。本文レコード解析、基本の Markdown 描画、CLI と実行可能 JAR を実装しました。拡張形式の罫線表について、結合見出しや帳票の入力欄、隣り合う表と本文の境界判定を移植しました。

## 罫線表と本文の比較

2026-12-30 に Node.js 版の `dist/cli.js` と Java 版の実行可能 JAR を、同じ入力に対して `--front-matter exclude --summary` で実行しました。Node.js 版の公開資料一覧 `tests/public-jtd-sources.jsonl` の SHA-256 と一致した 205 種類の JTD で、標準出力、標準エラー、終了コードが一致しました。既存の検証用文書と合成入力を合わせた 106 件でも同じ結果でした。追加の合成入力は一時領域で生成しました。

徳島県の指定化学物質取扱量報告書では、事業所情報と業種欄の間で表を区切り、担当者の連絡先をセル内改行でつなぎます。全角空白だけの行は空行として扱い、本文中の字下げや記入欄にある全角空白は保持します。

## 埋め込み画像の比較

2026-12-30 に両版の CLI で `--assets-dir`、`--out`、`--summary-out`、`--summary`、`--front-matter exclude` を指定しました。公開 JTD 205 種類では抽出対象が 0 件で、空の manifest と Markdown、レポート、診断が一致しました。

Node.js 版の検証用文書 13 件のうち 3 件で JPEG 3 点と PNG 1 点を抽出しました。画像のバイト列と manifest.json、本文中のリンクが一致し、空白と括弧を含む別ディレクトリの画像へ移動できることを確認しました。さらに JPEG と PNG の末尾を片方ずつ壊した 2 件で、破損した画像だけを除外し、元の画像番号と警告が両版で一致しました。

`mvn test` で ImageExportTest を実行できます。テストでは POIFS で小さな JTD を組み立て、両形式の抽出、各形式の破損と残る画像の番号、レポートが既にある場合の出力取り消しを確認します。上流のファイルや外部のサンプルは不要です。

## CLI の引数と出力先

Node.js 版と Java 版の CLI を別々の一時ディレクトリで実行し、49 通りの終了コードと、入力・既存 Markdown・レポート・画像ディレクトリ内の既存ファイルの内容を確認しました。単独の `-` はパスとして受け付けます。`--front-matter` が複数回現れた場合は最後の値を検証します。末尾が区切り文字のファイル名や、末尾が `.` または `..` の出力先は、書き込みを始める前に拒否します。

ビルドごとに異なる版数は YAML と Markdown のバイト数に反映されます。ファイル操作に失敗したときの診断には実行環境固有の文言が入ります。`mvn test` では CliArgsTest が引数の解釈を、ImageExportTest が既存出力との競合時の取り消しを検証します。

JDK 17 の `--release 8` でコンパイルし、実行可能 JAR のルートに含まれる通常クラスは依存ライブラリを含めてクラスファイルのメジャー版が 52 以下でした。JDK 17・25・27 でヘルプ、版数、見出しのある文書の変換、診断と集計の出力先を確認しました。Java 8 実機での起動は未検証です。
