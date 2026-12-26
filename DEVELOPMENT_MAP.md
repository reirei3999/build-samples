# Build Samples 開発状況マップ

reirei3999（オーナー）と Valiente-4649（共同開発者）が MOD 自体の進捗・担当・次の作業を確認するための GitHub 上の共通メモです。ゲーム内の建築進捗を表示するマップではありません。

## 目的と構成

Minecraft 26.3 用の Fabric MOD として、SAO 再現サーバーの建築・マップ制作を効率化します。再利用できる建築サンプルを増やし、素材を選び替えながら直感的に配置できることを目指します。

導入方針は、クライアントだけで完結する機能はクライアント側に置き、サーバー側の処理が必要な機能はサーバー側と連携することです。配置・キャプチャ・Undo/Redo はサーバー側でワールドを読み書きし、UI・ゴーストプレビューはクライアント側で描画します。専用サーバーとクライアントの両方に MOD と Fabric API を入れると専用 UI とゴーストプレビューが使えます（クライアント未導入の参加者も `/buildsamples` コマンドは利用可能）。シングルプレイではプレイする環境に導入します。

| 層 | 現行の構成 |
| --- | --- |
| コマンド入口 | `BuildSamples` が `SampleCommands` を登録。`/buildsamples` から一覧・プリセット・登録・配置・素材置換・Undo/Redo を操作する。 |
| サンプルと保存 | `BuildingSample` が13カテゴリ・ブロック状態・役割を表現。`SampleRegistry` は同梱カタログ（192種）と、ワールドに永続化される `WorldSamples` を扱う。 |
| スキーマティック取り込み | `SchematicImporter` が Sponge v2/v3 の `.schem` と旧 MCEdit の `.schematic` を読み込み、`RoleInferrer` が素材置換に使う役割を推定する。 |
| ワールド編集・履歴 | `SampleCapture` で範囲を採取し、`SampleTransform` と `BuildEdits` で回転・反転・配置・置換を処理する。`EditHistory` がプレイヤー別の Undo/Redo（最大50件）を保持し、`BuildEditEvents.AFTER_EDIT` が成功した編集を通知する。 |
| 素材・テーマルール | `Replacement`、`ReplacementParser`、`MaterialPresets`、`ThemePresets` がブロック・タグ・役割による置換、木材/石材/ガラス系プリセット、7種のテーマプリセットを扱う。 |
| クライアント UI・プレビュー | `BuildSamplesClient`、`SampleBrowserScreen`、`GhostPreviewRenderer`、`PreviewHudOverlay`、`ClientNetworkHandler` / `ServerNetworkHandler` がサンプルブラウザ・テーマ/素材ピッカー・ゴーストプレビュー設置・ホットキー・カスタム登録 UI を提供する。 |

## 機能と進捗

**実装済み**：`main` に反映済み ／ **進行中**：作業中で、現行の基盤には未反映 ／ **予定**：今後着手する候補

| 機能 | 状況 | 現在地 |
| --- | --- | --- |
| Fabric 基盤と内蔵サンプル | 実装済み | [PR #1](https://github.com/reirei3999/build-samples/pull/1) でコマンド基盤と初期サンプル5種を追加。 |
| 開発状況マップ | 実装済み | [PR #2](https://github.com/reirei3999/build-samples/pull/2) で共同開発者向けの進捗共有メモ（本ファイル）を作成。 |
| カスタムサンプル登録・インポート | 実装済み | `/buildsamples capture` またはゲーム内 UI のカスタム登録タブ（`C` キーで Pos1/Pos2 指定）で採取できる。[PR #5](https://github.com/reirei3999/build-samples/pull/5) で `/buildsamples import` を追加し、サーバーの `config/build_samples/schematics/` に置いた WorldEdit `.schem` / `.schematic` もワールドに登録できる。 |
| 配置と素材・ブロック置換 | 実装済み | `/buildsamples place` / `swap` およびゲーム内 UI から回転・反転・木材/石材/役割別/テーマ置換ができる。 |
| SAO 向けサンプルの拡充 | 実装済み | [PR #3](https://github.com/reirei3999/build-samples/pull/3) で12カテゴリ・計57種に拡充し、7種のテーマプリセット（`theme_*`）を追加。[PR #6](https://github.com/reirei3999/build-samples/pull/6) で屋根・建築講座を参考にした13種を追加し、計70種になった。追加分は [README の一覧](README.md#屋根建築講座を参考にしたサンプル)を参照。 |
| 植栽と凹凸パターン | 実装済み | 葉・木材・花を個別に置換できる植栽30種と、壁・生垣・外壁・屋根の凹凸パターン12種を追加し、13カテゴリ・計112種になった。詳しくは [README](README.md#植栽と凹凸パターン) を参照。 |
| 直感的な UI とゴーストプレビュー | 実装済み | [PR #4](https://github.com/reirei3999/build-samples/pull/4) でゲーム内サンプルブラウザ UI（12カテゴリ・検索・7種テーマ・素材/部位別ピッカー・カスタム登録）、Fortnite クリエイティブ風のゴーストプレビュー設置、ホットキー、Undo/Redo を追加。 |
| 家のパーツ合成と素材配合 | 実装済み | [PR #11](https://github.com/reirei3999/build-samples/pull/11) で家の屋根・壁面・床の差し替えと、複数ブロックの割合ミックスを追加。 |
| マルチプレイ安全ガードと永続 Undo/Redo | 実装済み | [PR #9](https://github.com/reirei3999/build-samples/pull/9) で権限・体積制限・上書き確認と、再起動後も残る Undo/Redo を追加。 |
| UI からのインポート・お気に入り・カスタム管理 | 実装済み | [PR #10](https://github.com/reirei3999/build-samples/pull/10)。 |
| ばらまき配置・線/面の連続配置 | 実装済み | [PR #14](https://github.com/reirei3999/build-samples/pull/14)。 |
| キャプチャ範囲の視線指定と ±1 微調整 | 実装済み | [PR #15](https://github.com/reirei3999/build-samples/pull/15)。 |
| ブロックアイコンの素材ピッカーと一覧の状態保存 | 実装済み | [PR #16](https://github.com/reirei3999/build-samples/pull/16)、[PR #17](https://github.com/reirei3999/build-samples/pull/17)。 |
| 設置ごとの劣化バリエーションと街並みパレット | 実装済み | [PR #18](https://github.com/reirei3999/build-samples/pull/18)。 |
| v0.2.0 リリース | 実装済み | 上記をまとめた [v0.2.0](https://github.com/reirei3999/build-samples/releases/tag/v0.2.0) を公開。 |
| サンプル選択時の 3D プレビュー | 実装済み | [PR #12](https://github.com/reirei3999/build-samples/pull/12) でドラッグで回せるインタラクティブな 3D プレビューを追加。 |
| インベントリ・手持ちブロックからの素材選択 | 実装済み | [PR #20](https://github.com/reirei3999/build-samples/pull/20)。 |
| v0.3.0 リリース | 実装済み | 上記をまとめた [v0.3.0](https://github.com/reirei3999/build-samples/releases/tag/v0.3.0) を公開。 |
| 3D プレビュー横の素材切り替え | 実装済み | テーマ・木材・石材・屋根材・保存済み街パレットを矢印で切り替え、3D モデルに即時反映。ブロックアイコンとインベントリからの個別指定も利用可能。 |
| 既存サンプルの編集 | 実装済み | [PR #24](https://github.com/reirei3999/build-samples/pull/24) で、サンプルをワールドに配置して手直しし、同じ ID で再保存できる編集ボタンを追加。 |
| サンプル一覧の表示領域拡大 | 実装済み | [PR #25](https://github.com/reirei3999/build-samples/pull/25) で、ブラウザのレイアウトを調整して一覧を拡大。 |
| 家の合成・素材配合の 3D プレビュー | 実装済み | [PR #26](https://github.com/reirei3999/build-samples/pull/26) で、変更を即時反映し、ドラッグで回転・スクロールで拡大縮小できるプレビューを追加。 |
| v0.4.0 リリース | 実装済み | [v0.4.0](https://github.com/reirei3999/build-samples/releases/tag/v0.4.0) に素材切り替え、既存サンプルの編集、一覧のレイアウト改善、合成・素材配合の 3D プレビューを収録。 |
| テーマ切り替え時の手動素材の保持 | 実装済み | [PR #27](https://github.com/reirei3999/build-samples/pull/27) で、テーマを切り替えても手動で指定した素材を優先するように修正。 |
| サイズを調整できる豆腐建築 | 実装済み | [PR #28](https://github.com/reirei3999/build-samples/pull/28) で、幅・奥行き・階の高さ・階数を調整し、壁・屋根・窓・床のパーツを差し替えられる豆腐建築を家の合成に追加。 |
| v0.5.0 リリース | 実装済み | [v0.5.0](https://github.com/reirei3999/build-samples/releases/tag/v0.5.0) にテーマ切り替え時の手動素材の保持と、サイズを調整できる豆腐建築を収録。 |
| v0.6.0 リリース | 実装済み | [v0.6.0](https://github.com/reirei3999/build-samples/releases/tag/v0.6.0) に [PR #30](https://github.com/reirei3999/build-samples/pull/30) の煙突・屋根裏の窓（ドーマー）の切り替えと配置設定、および [PR #31](https://github.com/reirei3999/build-samples/pull/31) の `新規ワールド.zip` から取り込んだ編集済みサンプル 32 件（全 7 テーマ向けに素材ロールを補正）を収録。 |
| v0.7.0 リリース | 実装済み | Muse 製のサンプル 80 件を追加し、同梱サンプルは計 192 件に（[PR #33](https://github.com/reirei3999/build-samples/pull/33)）。豆腐建築の屋根の隙間と外観を改善し（[PR #34](https://github.com/reirei3999/build-samples/pull/34)）、軒と壁上端の角を塞ぎ（[PR #35](https://github.com/reirei3999/build-samples/pull/35)）、2 種の片流れ屋根を穴のない一枚の勾配面に再構築（[PR #36](https://github.com/reirei3999/build-samples/pull/36)）。 |
| 家生成（House Generator） | 実装済み | [PR #39](https://github.com/reirei3999/build-samples/pull/39) で間取り→ベイ壁→高さマップ屋根6種の生成コアと `/buildsamples house <origin> [seed]` コマンドを追加。 |
| v0.8.0 リリース | 実装済み | [v0.8.0](https://github.com/reirei3999/build-samples/releases/tag/v0.8.0) に家生成を収録。 |
| 家生成 UI | 実装済み | ブラウザの「家生成」からシード・リロール・屋根6種・階数1〜3・基礎／ポーチ／煙突を調整し、3Dプレビューとゴースト設置（素材配合・回転・Undo対応）。サーバーは仕様（Spec）から同じ家を再生成して配置。 |
| v0.9.0 リリース | 実装済み | 家生成 UI を収録。 |
| 家生成の室内壁・階段 | 実装済み | ベイ境界の室内壁（開口付き）と北壁沿いの直階段（天井スラブ開口付き）を自動生成。UI で個別に ON/OFF 可能。 |
| v0.10.0 リリース | 準備中 | 家生成の室内壁・階段を収録予定。 |
| 建築の試運用と使い方の整備 | 予定 | サンプルの選択・素材変更・ゴースト設置を実運用で試し、使いにくい点と不足するサンプルを Issue にまとめる。 |

## 担当と関連リンク

未確定の担当は未割当のままにし、決まった時点で GitHub のユーザー名と Issue / PR のリンクを記入します。

| 作業 | 担当 | Issue / PR |
| --- | --- | --- |
| コマンド基盤（完了） | — | [PR #1](https://github.com/reirei3999/build-samples/pull/1) |
| 開発状況マップ（完了） | — | [PR #2](https://github.com/reirei3999/build-samples/pull/2) |
| SAO 向けサンプルの拡充（完了） | — | [PR #3](https://github.com/reirei3999/build-samples/pull/3) |
| 直感的な UI とゴーストプレビュー（完了） | — | [PR #4](https://github.com/reirei3999/build-samples/pull/4) |
| WorldEdit `.schem` / `.schematic` インポート（完了） | — | [PR #5](https://github.com/reirei3999/build-samples/pull/5) |
| 屋根・建築講座ベースのサンプル追加（完了） | — | [PR #6](https://github.com/reirei3999/build-samples/pull/6) |
| 建築の試運用と使い方の整備 | 未割当 | — |

## 次にやること

1. 実ワールド（シングルプレイとテストサーバー）で192種のサンプル、ブラウザ UI、ゴーストプレビュー、テーマ置換、Undo/Redo を試し、不足パーツや操作面の改善点を Issue に記録する。
2. 実際の `.schem` / `.schematic` ファイルで取り込みと素材置換を試し、互換性や使い方の改善点をまとめる。ワールド間での再利用に向けてエクスポート機能を検討する。
3. 試運用の結果をもとに、追加の SAO 階層テーマと大型建築サンプルを検討する。

## このマップの更新方法

1. 作業を始めるときは、対象の行に担当の GitHub ユーザー名・状況・関連 Issue または PR のリンクを記入する。
2. 進捗や担当が変わったら、このファイルを PR で更新する。機能と担当の両方の表に関係する場合は同じ PR で更新する。
3. 実装が `main` に入ったら「実装済み」に変更し、何が使えるようになったかとマージ済み PR を残す。

## ビルドと導入

1. JDK 25 を用意し、リポジトリ直下で `./gradlew clean build` を実行する（Windows は `gradlew.bat clean build`）。GitHub Actions もプッシュ・PR 時に同じビルドを実行し、MOD JAR を成果物として保存する。`v*` タグのプッシュ時には GitHub Releases にも添付する。
2. [GitHub Releases](https://github.com/reirei3999/build-samples/releases) またはローカルの `build/libs/` から MOD JAR（`-sources.jar` や `-dev.jar` ではないもの）を入手する。Minecraft 26.3 と Java 25 以上、Fabric Loader 0.20.1 以上の環境で、MOD JAR と Minecraft 26.3 対応の Fabric API（0.170.0 以上）を `mods/` に入れる。マルチプレイで UI とゴーストプレビューを使う場合はサーバーとクライアントの両方に入れる。
3. 起動後に `B` キーでサンプルブラウザを開くか、`/buildsamples list` でサンプルを確認する。ホットキー・コマンド例・権限・制限は [README](README.md) を参照。
