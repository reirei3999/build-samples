# Build Samples

Minecraft 26.3 用の Fabric MOD。SAO 再現サーバーなどで、アインクラッド風・中世ファンタジー風の建築パーツを再利用できます。コマンドに加えて、直感的なゲーム内サンプルブラウザ UI（13カテゴリ・テーマプリセット・素材/部位別置換・カスタム登録）、Fortnite クリエイティブ風のゴーストプレビュー設置、ホットキー、Undo/Redo に対応しています。v0.8.0 からは、シードで再現できる家生成（間取り・屋根6種・基礎／ポーチ／煙突）も入っています。進捗や担当は[開発状況マップ](DEVELOPMENT_MAP.md)で共有します。

## Setup

Build with **JDK 25** and `./gradlew build` (Windows: `gradlew.bat build`). Put the resulting mod JAR from `build/libs/` (not the sources JAR) and Fabric API in both the Fabric 26.3 server's `mods/` directory and client `mods/` directory (works in single-player as well). Dedicated server users without the client mod can still use all `/buildsamples` commands.

## In-Game UI, Ghost Preview & Hotkeys

**[日本語クイックリファレンス（v0.9.0）](QUICK_REFERENCE.md)** — 操作・コマンド早見表とサーバー側 MOD の要否。

All keybindings are customizable under **Controls → Build Samples**:

| Default Key | Action |
| --- | --- |
| `B` | Open Sample Browser UI (13 categories, search, 7 ThemePresets, material/role swap picker, custom sample capture tab) |
| `Right-Click` / `V` | Place the active ghost preview in the world |
| `R` (`Shift+R`) | Rotate ghost preview 90° clockwise (counter-clockwise) |
| `M` | Cycle mirror (`None` / `X` / `Z`) |
| `G` | Cycle grid snap (`1x` / `2x` / `4x` / `8x`) |
| `K` | Lock / unlock preview position to inspect from all sides |
| `[` / `]` | Nudge preview height Y `-1` / `+1` |
| `Left` / `Right` | Nudge locked preview X `-1` / `+1` |
| `Up` / `Down` | Nudge locked preview Z `-1` / `+1` |
| `H` | Cycle preview layer mode (All layers / Single Y-layer / Up to Y) |
| `Page Up` / `Page Down` | Raise / lower the preview slice by one block |
| `U` | Reroll per-placement variation / weathering seed |
| `Alt + Scroll` | Adjust air-placement distance (`3`–`32` blocks) |
| `X` | Exit ghost preview mode |
| `Z` / `Y` | Undo / Redo your last build edit |
| `C` | Mark capture Pos 1 / Pos 2 at the aimed-at block (feet if nothing is hit) |
| `-` / `=` | Shrink / expand the capture range by one block on the side you're looking toward |

The HUD shows the layer mode and the selected Y relative to the sample origin. Slicing only changes what you see, not what is placed. Red outlines mark visible preview cells that would change existing non-air blocks; the HUD counts overlaps across the whole sample, including hidden layers.

- **Import:** As a game master, put a `.schem` or `.schematic` file in the server's `config/build_samples/schematics/` folder (your local config in single-player). Open **Browse → Import**, select a file, choose its category and sample name, and click **Import**.
- **Manage:** Select a captured or imported sample and click **Manage** to rename it or confirm deletion. Changes are saved in the current world and synced to connected clients. Built-in samples cannot be changed.
- **Edit a sample:** Select a sample and click **Edit** to place it in the world for editing. Change the placed blocks, then press `B` and click **Save** in the Capture tab to save under the same ID.
- **Favorites:** Select any sample and click **Pin** or **Unpin**. Use **Favorites** at the top of the browser to show only pinned samples. Pins are saved by sample ID in your client config and are not shared with the server.
- **Browser layout:** The sample list gets more space; on wider screens it sits beside the preview.
- **3D Preview (v0.4.0):** Select a sample, drag its model to orbit, or scroll over it to zoom. Use **Auto** to toggle rotation and **Reset** to restore the view. Use the **< / >** buttons beside the model to cycle theme, wood, stone, roof, and saved town palettes; the model updates with each step. Click a material name to open the block icon picker. For individual block overrides, choose a role (such as `@wall` or `@roof`) and use the grid, inventory, or held block.
- **Capture:** Aim at a block and press `C`, or open the **Capture** tab while aiming and use the Pos 1 / Pos 2 buttons. The green wireframe shows the selected region and the HUD shows its live X × Y × Z dimensions. **Look ±1** moves the face toward or away from your view direction, including up and down; the **X/Y/Z ±1** buttons adjust the positive face of the chosen axis. Each dimension stays at least one block wide.
- **Batch placement (一括配置):** Open **Browse → Batch**. Use **Line** for walls, fences, or street trees, **Plane** for floors and larger grids, or **Scatter** for trees, bushes, and props. Select a sample for repeat placement, or scatter the selected sample, the browser category (or selected sample's category), a tag/keyword, or your favorites. Configure the batch, then choose **Start ghost preview**, aim/lock as usual, and place with **Right-Click** or **V**. One Undo or Redo covers the entire batch.
- Batch layer slicing is relative to the batch origin. Red outlines also flag overlapping copies, with the later instance winning when two cells share a position. Large previews show a sampled set of block models and mark the instance anchors; placement still includes the full layout.
- **Scatter** uses a circular area and a minimum horizontal distance between sample anchors, not between their outer edges. Increase spacing for larger props. Ground snapping finds air or replaceable vegetation over a sturdy surface within 32 blocks above or below the anchor Y and aligns the lowest non-air sample cell to it. The batch is rejected if the requested count cannot be laid out or any ground-snapped anchor has no usable surface. Change the seed or press **Reroll seed** for another arrangement; placement uses the previewed seed and rejects changed snapped heights.
- **Palettes (街ごとの素材セット):** Open **Palettes** (`素材セット`) from the browser toolbar to save, edit, rename, delete, or one-click apply named material sets (`wall`, `roof`, `frame`, `trim`, `floor`, `glass`, `foliage`, theme, and weathering settings) persisted as shareable JSON files under `config/build_samples/palettes/`.
- **Per-Placement Variation (置くたびに変化):** Cycle **Wear** (`風化`: `Off` / `Subtle` / `Cracked` / `Mossy` / `Weathered` / `Overgrown`) in the browser inspector or press `U` to reroll the seed. In `Per-Place` mode the seed advances automatically after each placement; in `World Pos` mode variation follows world coordinates deterministically.

### 家のパーツ合成・素材配合

1. `B` キーでブラウザを開き、**家を合成**を選びます。元の家は同梱の `dormer_hearth_cottage` や `hip_roof_bay_workshop` などから選べます。
2. 屋根、方角ごとの壁・窓、Y 座標ごとの床を選び、同じカテゴリのサンプルに差し替えます。パーツは元の位置に合わせて調整されます。方角は配置時の回転・反転をかける前のものです。
3. **素材配合**では役割または個別パーツを選び、例として `stone_bricks*60,cracked_stone_bricks*25,mossy_stone_bricks*15` を適用できます。比率の合計は100でなくても構いません。任意のシードを指定すると、同じサンプルとシードで同じ配合になります。
   合成・素材配合画面の 3D プレビューに変更が即時反映されます。ドラッグで回転し、スクロールで拡大・縮小できます。
4. ゴーストプレビューを開始し、右クリックまたは `V` で配置します。再利用する場合は合成画面で ID を入力して**カスタムサンプルとして保存**を選びます。合成した形状と配合済みの素材がワールドに登録されます。

### 家生成（v0.8.0〜、UIは v0.9.0〜）

ランダムな家を叩き台にして、好みに合わせて直してから設置できます。室内壁と階段は生成しますが、家具などの内装は生成しません。

1. `B` キーでブラウザを開き、**家生成**を選びます。シード入力／リロール、屋根6種（切妻・寄棟・マンサード・片流れ・交差切妻・陸屋根）、階数1〜3、基礎／ポーチ／煙突／室内壁／階段の有無を調整すると、3Dプレビューに即時反映されます。窓の密度は方角で変わります。
2. **ゴーストプレビュー設置**で通常のゴースト配置へ移ります。回転・反転・素材配合・Undo/Redo もそのまま効きます。同じシードでは同じ家が再現されます。
3. コマンドだけでも生成できます：`/buildsamples house ~ ~ ~`（シード指定は `/buildsamples house ~ ~ ~ 42`）。

## Commands

| Command | Example |
| --- | --- |
| List samples, optionally by category | `/buildsamples list roof` |
| Browse additional pages of samples | `/buildsamples list page 2` |
| Find named presets by prefix | `/buildsamples presets oak_to_` |
| Find themed palettes | `/buildsamples presets theme_` |
| Save an inclusive region as a reusable sample | `/buildsamples capture sao:gate wall ~ ~ ~ ~4 ~3 ~` |
| List available WorldEdit schematic files | `/buildsamples import` |
| Import a schematic as a custom sample | `/buildsamples import "Town Gate.schem" gate sao:town_gate` |
| Place a sample with optional rotation, mirror and replacement rules | `/buildsamples place build_samples:roof_edge ~ ~ ~ 90 x with @roof=%oak_to_spruce @wall=minecraft:stone_bricks` |
| Place a themed sample with a roof override | `/buildsamples place build_samples:aincrad_gable_roof ~ ~ ~ with @roof=%deepslate_tile_to_brick theme_forest_village` |
| Repeat a sample in a line | `/buildsamples line build_samples:roof_edge ~ ~ ~ east 6` |
| Repeat in a plane (4 columns × 3 rows, strides 3 and 4) | `/buildsamples plane build_samples:roof_edge ~ ~ ~ east 4 3 3 4` |
| Scatter eight props in a 12-block radius, with spacing 4 and ground snap | `/buildsamples scatter category:prop ~ ~ ~ 12 8 4 true false true seed 42` |
| Swap materials in an existing inclusive region | `/buildsamples swap ~ ~ ~ ~8 ~4 ~8 stone_brick_to_deepslate_tile` |
| Confirm a high-overwrite placement or swap | `/buildsamples confirm` |
| Undo / Redo your last edit | `/buildsamples undo` / `/buildsamples redo` |
| Save a town/floor material palette | `/buildsamples palette save floor1_town wall=stone_brick roof=deepslate frame=spruce weathering=mossy seed=per_placement` |
| List, inspect, apply, rename, delete, or clear palettes | `/buildsamples palette list` / `show` / `apply` / `rename` / `delete` / `clear` |
| Generate a house at an origin, optionally from a seed | `/buildsamples house ~ ~ ~ 42` |
| Place with weathering or a saved palette | `/buildsamples place build_samples:roof_edge ~ ~ ~ with palette:floor1_town` or `weather_cracked seed=random` |

- 192 built-in samples: `wall` (壁), `window` (窓), `roof` (屋根), `floor` (床), `pillar` (柱), `arch` (アーチ), `gate` (門), `balcony` (バルコニー), `stair` (階段), `tower` (塔), `prop` (街灯・露店・井戸など), `other` (その他), `plant` (植栽). Append `page <n>` to `list` or `presets`, after any category or prefix. Tab completion shows sample IDs, categories, angles, mirrors, matching preset names, and the selected sample's roles.
- World edits and captures are limited to loaded chunks inside the world border. Capture skips air and block entities, does not capture entities, and anchors the sample to the minimum corner. Captured wall/window/roof/floor cells get that category's role.
- To import, put Sponge v2/v3 `.schem` or legacy MCEdit `.schematic` files in the server's `config/build_samples/schematics/` folder (created by `/buildsamples import`). `/buildsamples import <file> [<category> [<sample>]]` tab-completes filenames; quote names with spaces. The category defaults to `other`, and the ID defaults to `imported:<sanitized_filename_without_extension>`. Imported samples are saved in the current world, skip air and unsupported legacy block IDs, and infer roles for placement rules and themes. Entities and block-entity data are not imported.
- If a mod update adds a built-in sample with the same ID as a saved custom sample, listing and placement use the saved sample in that world.
- Placement mirrors first across `x` or `z` (or `none`), then rotates clockwise by `0`, `90`, `180` or `270` degrees around the supplied origin. All of those options can be omitted before `with`.
- `line <sample> <origin> <direction> <count> [<stride>] [with <rules>]` and `plane <sample> <origin> <direction> <columns> <rows> [<stride> [<rowStride>]] [with <rules>]` use a cardinal direction. Plane rows advance clockwise from that direction (east → south, for example). A stride is the distance between origins; omit it or use `0` to place adjacent sample extents. The browser also applies its selected rotation and mirror to repeats.
- `scatter <group> <center> <radius> <count> <spacing> <randomRotation> <mirror> <groundSnap> [seed <long>] [with <rules>]` accepts `category:<category>`, `tag:<keyword>` (name/category substring or exact role), `all`, or an ID. Use `scatter samples "namespace:first,namespace:second" ...` for an explicit group. The three switches are `true`/`false`; rotations are in 90° increments, and mirroring can choose X, Z, or neither. Batch size is capped at 256 instances; scatter radius is 1–128 and explicit repeat strides are at most 1024 blocks.
- Rules are space-separated and the first applicable rule for each block wins. Use `oak_planks=spruce_planks` for specific blocks, `#minecraft:planks=minecraft:stone_bricks` for a tag, or a named family preset such as `oak_to_spruce`, `stone_brick_to_deepslate_tile`, or `clear_glass_to_blue_stained_glass`. Family presets convert corresponding wood, masonry, or glass shapes and leave unmatched parts alone.
- During placement, use `@roof=deepslate_tile_stairs` for an exact block or `@roof=%oak_to_spruce` for a shape-preserving family replacement on that role only. Samples can have roles such as `wall`, `roof`, `frame`, `trim`, and `window`. Put a role override before the theme to give it priority. Regions do not retain sample roles after placement, so role rules and themes are not available with `swap`.
- A placement rule such as `@wall=stone_bricks*60,cracked_stone_bricks*25,mossy_stone_bricks*15~42` applies a weighted mix. Weights are positive integers; `~42` is an optional seed (default: 0). Use `@part/wall_north=stone_bricks*2,mossy_stone_bricks*1` to target one face of a house. The mixer UI gives part mixes priority over role mixes and presets.
- Themes: `theme_aincrad_stone_town` (アインクラッドの石造りの街), `theme_starting_city` (はじまりの街), `theme_dark_elf_castle` (ダークエルフの城), `theme_forest_village` (森の村), `theme_desert_caravan` (砂漠の宿場), `theme_snow_keep` (雪の砦), and `theme_nether_citadel` (ネザーの城塞). Themes color recognized materials by role while preserving available shapes and leaving unassigned details such as iron bars and water alone.
- Region swaps include the matching half of a door, tall plant, or bed even if only one half is selected. Both halves must be in loaded chunks within the world border.
- Region swaps retain block-entity data only when the replacement supports the same block-entity type (for example, oak sign to spruce sign). In Minecraft 26.3, chests and trapped chests have different block-entity types, so a chest's contents are not transferred to a trapped chest. Per-player undo/redo keeps up to 50 edits in the world save across server restarts, via `/buildsamples undo` / `/buildsamples redo` or the `Z` / `Y` hotkeys. Undo/redo refuses the entire edit if any target no longer matches the expected block type; state-only differences, such as changed fence connections, do not block it. History does not track block-entity contents or indirect neighbor drops.

### Multiplayer safety

The server creates `config/build-samples.json` at startup if it is missing. Restart after changing it:

```json
{
  "permissionLevel": 2,
  "allowCreative": true,
  "maxBlockVolume": 32768,
  "allowedDimensions": [],
  "overwriteWarningThreshold": 256
}
```

- Placement, swapping, capture, import, saving a composition, and undo/redo require the configured OP level (0–4) **or** creative mode when `allowCreative` is true. Set it to false to require OP permission even for creative players.
- `maxBlockVolume` (1–32768) counts the full selection, schematic dimensions, or the sample's bounding box, including empty space. Batch placement sums the sample volumes of all instances, not the empty gaps between them. A swap also cannot change more blocks than the limit after including linked halves.
- `allowedDimensions` accepts dimension IDs such as `minecraft:overworld`; an empty list allows all dimensions. Undo/redo checks the saved edit's dimension.
- Placement, swaps, and undo/redo respect the server's spawn protection, even when creative mode grants Build Samples permission.
- A placement or swap that would change **more than** `overwriteWarningThreshold` existing non-air blocks waits for the same player to run `/buildsamples confirm` within 30 seconds, including placements from the ghost preview. Confirmation requires the original dimension and unchanged, loaded target blocks. Non-player sources cannot confirm these edits.

## 植栽と凹凸パターン

**Plants / 植栽**（`/buildsamples list plant`）には、樹木（オーク、トウヒ、桜、柳、イトスギ風、中世の果樹、幻想的な古木など）、低木、生垣、花壇、プランター、トレリス、パーゴラ、つる植物、苔むした岩や切り株、庭園アーチの30種があります。ブラウザの部位別ピッカーで、サンプルに含まれる葉（`leaf`）、木材（`wood`）、花（`flower`）を個別に変更できます。

```
/buildsamples place build_samples:rose_garden_arch ~ ~ ~ with @leaf=cherry_leaves @wood=%oak_to_spruce @flower=allium
```

凹凸パターンは `wall_relief_`（壁）、`hedge_relief_`（生垣）、`facade_relief_`（外壁）、`roof_relief_`（屋根）の4系列です。それぞれ `flat`（平坦）、`layered`（2層）、`deep`（3層）があり、壁・生垣・外壁は前後方向、屋根は高さ方向に凹凸が増えます。ブラウザで `relief` を検索すると12種をまとめて表示できます。

## 屋根・建築講座を参考にしたサンプル

ID の先頭には `build_samples:` を付けます。

| カテゴリ | サンプル ID | 見どころ |
| --- | --- | --- |
| `roof` | `bargeboard_gable_roof` | 破風板と張り出した軒がある切妻屋根 |
| `roof` | `long_ridge_hip_roof` | 四方から棟へ傾斜し、隅に角階段を使った寄棟屋根 |
| `roof` | `barn_gambrel_roof` | 上部が緩く下部が急な腰折れ屋根 |
| `roof` | `terraced_mansard_roof` | 四方の急勾配と手すり付きの平らな頂部を持つマンサード屋根 |
| `roof` | `steep_a_frame_roof` | 1 ブロック内側に進むごとに 2 ブロック上がる急勾配の A フレーム屋根 |
| `roof` | `octagonal_conical_cap` | 八角形の軒から先端に向けて絞った塔の円錐風屋根 |
| `roof` | `shallow_shed_roof` | 下付きと上付きのハーフブロックで緩勾配を作る片流れ屋根 |
| `roof` | `gabled_dormer_roof` | 主屋根の斜面に小さな切妻の屋根窓を設けた屋根 |
| `wall` | `recessed_timber_facade` | 突き出した柱と横梁、奥まった窓で三層の奥行きを付けた壁面 |
| `window` | `projecting_bay_window` | 三面にガラスがあり、腰掛けのある張り出し窓 |
| `prop` | `corbelled_twin_flue_chimney` | 張り出した笠と、上部が開いた二口の煙突 |
| `other` | `dormer_hearth_cottage` | 屋根窓、破風板、炉と煙突を組み合わせた小屋 |
| `other` | `hip_roof_bay_workshop` | 寄棟屋根、出窓、片流れの庇を組み合わせた工房 |

試しに `/buildsamples place build_samples:dormer_hearth_cottage ~ ~ ~ with theme_forest_village` で、屋根・壁・建具の配色をまとめて変更できます。例えばテーマの前に `@roof=%deepslate_tile_to_brick` を入れると、屋根材を優先して変更し、破風板（`trim`）にはテーマを適用できます。

参考: [マイクラモールの屋根デザイン講座](https://chanhino.com/minecraft-roof-design/) と Minecraft Wiki の [屋根の種類](https://minecraft.wiki/w/Tutorial:Roof_types)、[屋根の作り方](https://minecraft.wiki/w/Tutorial:Roof_construction_guidelines)、[建築に奥行きを出す方法](https://minecraft.wiki/w/Tutorial:Adding_beauty_to_constructions)。

## Extension points

- `api.BuildingSample` defines an ID, category and relative block states with optional role names. Add shipped examples to the bundled JSON files in `src/main/resources/data/build_samples/samples/`, registered in `SampleRegistry`. Captured samples are server-wide across dimensions and persisted in the world's overworld saved data.
- `BuildSamples.registry()` exposes `list`, `find` and `register`. `SampleCapture`, `SampleTransform`, `BuildEdits`, `Replacement` and `MaterialPresets` expose the same operations to future UI code, independently of Brigadier. Call world-reading and world-editing methods on the server thread.
- `BuildEditEvents.AFTER_EDIT` reports each successful edit batch with its level, optional actor UUID and sample ID, and immutable targeted before/after block states. A shared progress map can consume this without handling commands. The batch does not record indirect neighbor updates or block-entity data.
