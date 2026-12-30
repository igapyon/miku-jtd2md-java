# 上流ソースと Java クラスの対応

基準は Node.js 版のコミット 63eb328 です。

| 上流 | Java | 責務 |
| --- | --- | --- |
| `src/binary.ts` | `Binary.java` | 境界を確認して符号なし 32 ビット値を読む |
| `src/text-stream.ts` | `TextStream.java` | ブロックの復元、本文の文字単位と文字装飾フラグの読み取り |
| `src/text-records.ts` | `TextRecords.java` | ルビ、段落属性、コメント参照、表示切り替え |
| `cfb` 依存 | `cfb/JtdContainer.java` | Apache POI による名前付きストリームの読み取り |
| `src/markdown-text.ts` | `MarkdownText.java` | Markdown 本文のエスケープ |
| `src/markdown-renderer.ts` | `MarkdownRenderer.java` | 基本本文、見出し、リスト、ルビ、文字装飾の描画、全角空白を含む空行と Markdown 行頭記号の判定 |
| `src/hyperlink.ts` | `Hyperlink.java` | リンクレコードの読み取りとリンク先のエンコード |
| `src/ruled-table.ts` | `RuledTable.java` | 罫線段落・セル・空境界・限定的に復旧可能なセルの判定。従来形式と拡張形式の基本格子、横結合、限定的な破損セル復旧、空余白付き帳票の折り返し行とルビ、全幅見出しの手前の短い二列入力欄、前置き付きの二列・三列帳票、末尾の複数行入力欄、二段の分割ヘッダー、横罫線で囲まれた縦書きラベルと縦書き見出し、横罫線で区切られた複数行の統合、下線で分割された空欄の復元。冒頭の入力欄、結合見出し付きの明細、一覧、末尾の四項目欄、列位置の変化や全幅の設問による表の区切り、余白付きの記入枠を復元 |
| `src/markdown-table.ts` | `MarkdownTable.java` | セルのエスケープと Markdown 表の整形 |
| `src/notes.ts` | `Notes.java` | ルートの Note ストリームからコメント本文を読み取る |
| `src/images.ts` | `Images.java`、`JtdImage.java` | 埋め込み JPEG・PNG の抽出と画像データ |
| `src/embedded-reference.ts` | `EmbeddedReference.java` | 本文中の埋め込み参照の判定 |
| `src/cli.ts` | `Cli.java` | コマンド起動、ヘルプ、診断の出力 |
| `src/cli-args.ts` | `CliArgs.java` | 引数の読み取りと出力先の検証 |
| `src/cli-output.ts` | `CliOutput.java` | YAML、レポート、画像 manifest、上書きを防ぐ保存と失敗時の後片付け |
| `src/frames.ts` | `Frames.java` | 図形フレームの読み取り、水平線の判定、図形の診断 |
| `src/text-boxes.ts` | `TextBoxes.java` | 文字枠の抽出、完全な格子の復元、インラインまたは末尾への配置 |
| `src/index.ts` | `JtdConverter.java` | 入力上限と CFB 読み取り、ルートまたは単一文書シートの DocumentText を変換する暫定 API |

描画器を同じ入力で比較した結果、13 件すべてで出力が一致しました。拡張罫線表、破損セルの復旧、帳票を含む合成入力32件でも CLI 出力が一致しました。コメント付きサンプルでは、JTD から生成した脚注込みの Markdown が一致しました。画像付きサンプル3件では、画像4件のバイト列、リンク、画像抽出の診断が一致しました。実行可能 JAR のヘルプと画像付きサンプルでの成果物も比較しました。水平線と対応外・不完全な図形の CLI 出力も比較しました。文字枠の実ファイルと合成ケースも比較しました。
