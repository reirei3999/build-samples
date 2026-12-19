# Build Samples 開発状況マップ

reirei3999（オーナー）と Valiente-4649（共同開発者）が MOD 自体の進捗・担当・次の作業を確認するための GitHub 上の共通メモです。ゲーム内の建築進捗を表示するマップではありません。

## 目的と構成

Minecraft 26.3 用の Fabric MOD として、SAO 再現サーバーの建築・マップ制作を効率化します。再利用できる建築サンプルを増やし、素材を選び替えながら直感的に配置できることを目指します。

導入方針は、クライアントだけで完結する機能はクライアント側に置き、サーバー側の処理が必要な機能はサーバー側と連携することです。配置・キャプチャ・Undo/Redo はサーバー側でワールドを読み書きし、UI・ゴーストプレビューはクライアント側で描画します。専用サーバーとクライアントの両方に MOD と Fabric API を入れると専用 UI とゴーストプレビューが使えます（クライアント未導入の参加者も `/buildsamples` コマンドは利用可能）。シングルプレイではプレイする環境に導入します。

| 層 | 現行の構成 |
| --- | --- |
| コマンド入口 | `BuildSamples` が `SampleCommands` を登録。`/buildsamples` から一覧・プリセット・登録・配置・素材置換・Undo/Redo を操作する。 |
| サンプルと保存 | `BuildingSample` が12カテゴリ・ブロック状態・役割を表現。`SampleRegistry` は同梱カタログ（57種）と、ワールドに永続化される `WorldSamples` を扱う。 |
| ワールド編集・履歴 | `SampleCapture` で範囲を採取し、`SampleTransform` と `BuildEdits` で回転・反転・配置・置換を処理する。`EditHistory` がプレイヤー別の Undo/Redo（最大50件）を保持し、`BuildEditEvents.AFTER_EDIT` が成功した編集を通知する。 |
| 素材・テーマルール | `Replacement`、`ReplacementParser`、`MaterialPresets`、`ThemePresets` がブロック・タグ・役割による置換、木材/石材/ガラス系プリセット、7種のテーマプリセットを扱う。 |
| クライアント UI・プレビュー | `BuildSamplesClient`、`SampleBrowserScreen`、`GhostPreviewRenderer`、`PreviewHudOverlay`、`ClientNetworkHandler` / `ServerNetworkHandler` がサンプルブラウザ・テーマ/素材ピッカー・ゴーストプレビュー設置・ホットキー・カスタム登録 UI を提供する。 |

## 機能と進捗

**実装済み**：`main` に反映済み ／ **進行中**：作業中で、現行の基盤には未反映 ／ **予定**：今後着手する候補

| 機能 | 状況 | 現在地 |
| --- | --- | --- |
| Fabric 基盤と内蔵サンプル | 実装済み | [PR #1](https://github.com/reirei3999/build-samples/pull/1) でコマンド基盤と初期サンプル5種を追加。 |
| 開発状況マップ | 実装済み | [PR #2](https://github.com/reirei3999/build-samples/pull/2) で共同開発者向けの進捗共有メモ（本ファイル）を作成。 |
| カスタムサンプル登録・インポート | 実装済み | `/buildsamples capture` およびゲーム内 UI のカスタム登録タブ（`C` キーで Pos1/Pos2 指定）、[PR #5](https://github.com/reirei3999/build-samples/pull/5) の WorldEdit `.schem` / `.schematic` インポートからワールドに保存できる。 |
| 配置と素材・ブロック置換 | 実装済み | `/buildsamples place` / `swap` およびゲーム内 UI から回転・反転・木材/石材/役割別/テーマ置換ができる。 |
| SAO 向けサンプルの拡充 | 実装済み | [PR #3](https://github.com/reirei3999/build-samples/pull/3) と [PR #6](https://github.com/reirei3999/build-samples/pull/6) で12カテゴリ・計70種の SAO/中世ファンタジー・建築講座ベースサンプルと7種のテーマプリセット（`theme_*`）を追加。追加分は [README の一覧](README.md#屋根建築講座を参考にしたサンプル)を参照。 |
| 直感的な UI とゴーストプレビュー | 実装済み | [PR #4](https://github.com/reirei3999/build-samples/pull/4) でゲーム内サンプルブラウザ UI（12カテゴリ・検索・7種テーマ・素材/部位別ピッカー・カスタム登録）、Fortnite クリエイティブ風のゴーストプレビュー設置、ホットキー、Undo/Redo を追加。 |
| 建築の試運用と使い方の整備 | 予定 | サンプルの選択・素材変更・ゴースト設置を実運用で試し、使いにくい点と不足するサンプルを Issue にまとめる。 |

## 担当と関連リンク

未確定の担当は未割当のままにし、決まった時点で GitHub のユーザー名と Issue / PR のリンクを記入します。

| 作業 | 担当 | Issue / PR |
| --- | --- | --- |
| コマンド基盤（完了） | — | [PR #1](https://github.com/reirei3999/build-samples/pull/1) |
| 開発状況マップ（完了） | — | [PR #2](https://github.com/reirei3999/build-samples/pull/2) |
| SAO 向けサンプルの拡充（完了） | — | [PR #3](https://github.com/reirei3999/build-samples/pull/3) |
| 直感的な UI とゴーストプレビュー（完了） | — | [PR #4](https://github.com/reirei3999/build-samples/pull/4) |
| 建築の試運用と使い方の整備 | 未割当 | — |

## 次にやること

1. 実ワールド（シングルプレイまたはテストサーバー）で57種のサンプルとゴーストプレビュー・テーマ置換を試し、不足パーツや操作面の改善点を Issue に記録する。
2. 必要に応じた追加の SAO 階層テーマ・大型建築サンプル・サンプルのインポート/エクスポート機能を検討する。

## このマップの更新方法

1. 作業を始めるときは、対象の行に担当の GitHub ユーザー名・状況・関連 Issue または PR のリンクを記入する。
2. 進捗や担当が変わったら、このファイルを PR で更新する。機能と担当の両方の表に関係する場合は同じ PR で更新する。
3. 実装が `main` に入ったら「実装済み」に変更し、何が使えるようになったかとマージ済み PR を残す。

## ビルドと導入

1. JDK 25 を用意し、リポジトリ直下で `./gradlew build` を実行する（Windows は `gradlew.bat build`）。
2. `build/libs/` の MOD JAR（`-sources.jar` ではないもの）と Fabric API を、Minecraft 26.3 の Fabric サーバーとクライアントの `mods/` に入れる。シングルプレイで試す場合はローカルの Fabric 環境に入れる。
3. 起動後に `B` キーでサンプルブラウザを開くか、`/buildsamples list` でサンプルを確認する。ホットキー・コマンド例・権限・制限は [README](README.md) を参照。
