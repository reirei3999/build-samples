# Build Samples

Minecraft 26.3 用の Fabric MOD。SAO 再現サーバーなどで、アインクラッド風・中世ファンタジー風の建築パーツを再利用できます。コマンドに加えて、直感的なゲーム内サンプルブラウザ UI（12カテゴリ・テーマプリセット・素材/部位別置換・カスタム登録）、Fortnite クリエイティブ風のゴーストプレビュー設置、ホットキー、Undo/Redo に対応しています。進捗や担当は[開発状況マップ](DEVELOPMENT_MAP.md)で共有します。

## Setup

Build with **JDK 25** and `./gradlew build` (Windows: `gradlew.bat build`). Put the resulting mod JAR from `build/libs/` (not the sources JAR) and Fabric API in both the Fabric 26.3 server's `mods/` directory and client `mods/` directory (works in single-player as well). Dedicated server users without the client mod can still use all `/buildsamples` commands.

## In-Game UI, Ghost Preview & Hotkeys

All keybindings are customizable under **Controls → Build Samples**:

| Default Key | Action |
| --- | --- |
| `B` | Open Sample Browser UI (12 category tabs, search, 7 ThemePresets, material/role swap picker, custom sample capture tab) |
| `Right-Click` / `V` | Place the active ghost preview in the world |
| `R` (`Shift+R`) | Rotate ghost preview 90° clockwise (counter-clockwise) |
| `M` | Cycle mirror (`None` / `X` / `Z`) |
| `G` | Cycle grid snap (`1x` / `2x` / `4x` / `8x`) |
| `K` | Lock / unlock preview position to inspect from all sides |
| `[` / `]` | Nudge preview height Y `-1` / `+1` |
| `Alt + Scroll` | Adjust air-placement distance (`3`–`32` blocks) |
| `X` | Exit ghost preview mode |
| `Z` / `Y` | Undo / Redo your last build edit |
| `C` | Mark Pos 1 / Pos 2 in-world for custom sample capture |

## Commands

| Command | Example |
| --- | --- |
| List samples, optionally by category | `/buildsamples list roof` |
| Browse additional pages of samples | `/buildsamples list page 2` |
| Find named presets by prefix | `/buildsamples presets oak_to_` |
| Find themed palettes | `/buildsamples presets theme_` |
| Save an inclusive region as a reusable sample | `/buildsamples capture sao:gate wall ~ ~ ~ ~4 ~3 ~` |
| Place a sample with optional rotation, mirror and replacement rules | `/buildsamples place build_samples:roof_edge ~ ~ ~ 90 x with @roof=%oak_to_spruce @wall=minecraft:stone_bricks` |
| Place a themed sample with a roof override | `/buildsamples place build_samples:aincrad_gable_roof ~ ~ ~ with @roof=%deepslate_tile_to_brick theme_forest_village` |
| Swap materials in an existing inclusive region | `/buildsamples swap ~ ~ ~ ~8 ~4 ~8 stone_brick_to_deepslate_tile` |
| Undo / Redo your last edit | `/buildsamples undo` / `/buildsamples redo` |

- 57 built-in samples: `wall` (壁), `window` (窓), `roof` (屋根), `floor` (床), `pillar` (柱), `arch` (アーチ), `gate` (門), `balcony` (バルコニー), `stair` (階段), `tower` (塔), `prop` (街灯・露店・井戸など), `other` (その他). Append `page <n>` to `list` or `presets`, after any category or prefix. Tab completion shows sample IDs, categories, angles, mirrors, matching preset names, and the selected sample's roles.
- Capture, placement and swapping require the server's game-master permission. Edits are limited to loaded chunks inside the world border and up to 32,768 cells. Capture skips air and block entities, does not capture entities, and anchors the sample to the minimum corner. Captured wall/window/roof/floor cells get that category's role.
- If a mod update adds a built-in sample with the same ID as a saved custom sample, listing and placement use the saved sample in that world.
- Placement mirrors first across `x` or `z` (or `none`), then rotates clockwise by `0`, `90`, `180` or `270` degrees around the supplied origin. All of those options can be omitted before `with`.
- Rules are space-separated and the first applicable rule for each block wins. Use `oak_planks=spruce_planks` for specific blocks, `#minecraft:planks=minecraft:stone_bricks` for a tag, or a named family preset such as `oak_to_spruce`, `stone_brick_to_deepslate_tile`, or `clear_glass_to_blue_stained_glass`. Family presets convert corresponding wood, masonry, or glass shapes and leave unmatched parts alone.
- During placement, use `@roof=deepslate_tile_stairs` for an exact block or `@roof=%oak_to_spruce` for a shape-preserving family replacement on that role only. Samples can have roles such as `wall`, `roof`, `frame`, `trim`, and `window`. Put a role override before the theme to give it priority. Regions do not retain sample roles after placement, so role rules and themes are not available with `swap`.
- Themes: `theme_aincrad_stone_town` (アインクラッドの石造りの街), `theme_starting_city` (はじまりの街), `theme_dark_elf_castle` (ダークエルフの城), `theme_forest_village` (森の村), `theme_desert_caravan` (砂漠の宿場), `theme_snow_keep` (雪の砦), and `theme_nether_citadel` (ネザーの城塞). Themes color recognized materials by role while preserving available shapes and leaving unassigned details such as iron bars and water alone.
- Region swaps include the matching half of a door, tall plant, or bed even if only one half is selected. Both halves must be in loaded chunks within the world border.
- Edits overwrite existing blocks at their targets. Region swaps retain block-entity data only when the replacement supports the same block-entity type (for example, oak sign to spruce sign). In Minecraft 26.3, chests and trapped chests have different block-entity types, so a chest's contents are not transferred to a trapped chest. Per-player undo/redo keeps up to 50 edits in memory per server session via `/buildsamples undo` / `/buildsamples redo` or the `Z` / `Y` hotkeys (does not restore block-entity contents or indirect neighbor drops).

## Extension points

- `api.BuildingSample` defines an ID, category and relative block states with optional role names. Add shipped examples to the bundled JSON files in `src/main/resources/data/build_samples/samples/`, registered in `SampleRegistry`. Captured samples are server-wide across dimensions and persisted in the world's overworld saved data.
- `BuildSamples.registry()` exposes `list`, `find` and `register`. `SampleCapture`, `SampleTransform`, `BuildEdits`, `Replacement` and `MaterialPresets` expose the same operations to future UI code, independently of Brigadier. Call world-reading and world-editing methods on the server thread.
- `BuildEditEvents.AFTER_EDIT` reports each successful edit batch with its level, optional actor UUID and sample ID, and immutable targeted before/after block states. A shared progress map can consume this without handling commands. The batch does not record indirect neighbor updates or block-entity data.
