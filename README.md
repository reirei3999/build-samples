# Build Samples

Minecraft 26.3 用の Fabric MOD。SAO 再現サーバーなどで、壁・窓・屋根・床などの建築パーツを再利用できます。コマンドに加えて、直感的なゲーム内サンプルブラウザ UI、Fortnite クリエイティブ風のゴーストプレビュー設置、ホットキー、Undo/Redo に対応しています。

## Setup

Build with **JDK 25** and `./gradlew build` (Windows: `gradlew.bat build`). Put the resulting mod JAR from `build/libs/` (not the sources JAR) and Fabric API in both the Fabric 26.3 server's `mods/` directory and client `mods/` directory (works in single-player as well). Dedicated server users without the client mod can still use all `/buildsamples` commands.

## In-Game UI, Ghost Preview & Hotkeys

All keybindings are customizable under **Controls → Build Samples**:

| Default Key | Action |
| --- | --- |
| `B` | Open Sample Browser UI (category tabs, search, material/role swap picker, custom sample capture tab) |
| `Right-Click` / `V` | Place the active ghost preview in the world |
| `R` (`Shift+R`) | Rotate ghost preview 90° clockwise (counter-clockwise) |
| `M` | Cycle mirror (`None` / `X` / `Z`) |
| `G` | Cycle grid snap (`1x` / `2x` / `4x` / `8x`) |
| `L` | Lock / unlock preview position to inspect from all sides |
| `[` / `]` | Nudge preview height Y `-1` / `+1` |
| `Alt + Scroll` | Adjust air-placement distance (`3`–`32` blocks) |
| `X` | Exit ghost preview mode |
| `Z` / `Y` | Undo / Redo your last build edit |
| `C` | Mark Pos 1 / Pos 2 in-world for custom sample capture |

## Commands

| Command | Example |
| --- | --- |
| List samples, optionally by category | `/buildsamples list roof` |
| Find named presets by prefix | `/buildsamples presets oak_to_` |
| Save an inclusive region as a reusable sample | `/buildsamples capture sao:gate wall ~ ~ ~ ~4 ~3 ~` |
| Place a sample with optional rotation, mirror and replacement rules | `/buildsamples place build_samples:roof_edge ~ ~ ~ 90 x with @roof=%oak_to_spruce @wall=minecraft:stone_bricks` |
| Swap materials in an existing inclusive region | `/buildsamples swap ~ ~ ~ ~8 ~4 ~8 stone_brick_to_deepslate_tile` |
| Undo / Redo your last edit | `/buildsamples undo` / `/buildsamples redo` |

- Categories: `wall`, `window`, `roof`, `floor`, `other`. Tab completion shows sample IDs, categories, angles, mirrors and matching preset names.
- Capture, placement and swapping require the server's game-master permission. Edits are limited to loaded chunks inside the world border and up to 32,768 cells. Capture skips air and block entities, does not capture entities, and anchors the sample to the minimum corner. Captured wall/window/roof/floor cells get that category's role.
- Placement mirrors first across `x` or `z` (or `none`), then rotates clockwise by `0`, `90`, `180` or `270` degrees around the supplied origin. All of those options can be omitted before `with`.
- Rules are space-separated and the first applicable rule for each block wins. Use `oak_planks=spruce_planks` for specific blocks, `#minecraft:planks=minecraft:stone_bricks` for a tag, or a named family preset such as `oak_to_spruce` or `stone_brick_to_deepslate_tile`. Presets convert corresponding wood or stone parts and leave unmatched parts alone. Placement also accepts `@roof=deepslate_tile_stairs` or `@roof=%oak_to_spruce` to change only that role. Regions do not retain sample roles after placement.
- Region swaps include the matching half of a door, tall plant, or bed even if only one half is selected. Both halves must be in loaded chunks within the world border.
- Edits overwrite existing blocks at their targets. Region swaps retain block-entity data only when the replacement supports the same block-entity type (for example, oak sign to spruce sign). In Minecraft 26.3, chests and trapped chests have different block-entity types, so a chest's contents are not transferred to a trapped chest. Per-player undo/redo keeps up to 50 edits in memory per server session via `/buildsamples undo` / `/buildsamples redo` or the `Z` / `Y` hotkeys (does not restore block-entity contents or indirect neighbor drops).

## Extension points

- `api.BuildingSample` defines an ID, category and relative block states with optional role names. Add shipped examples to `src/main/resources/data/build_samples/samples/catalog.json`; the bundled catalog contains one example per category. Captured samples are server-wide across dimensions and persisted in the world's overworld saved data.
- `BuildSamples.registry()` exposes `list`, `find` and `register`. `SampleCapture`, `SampleTransform`, `BuildEdits`, `Replacement` and `MaterialPresets` expose the same operations to future UI code, independently of Brigadier. Call world-reading and world-editing methods on the server thread.
- `BuildEditEvents.AFTER_EDIT` reports each successful edit batch with its level, optional actor UUID and sample ID, and immutable targeted before/after block states. A shared progress map can consume this without handling commands. The batch does not record indirect neighbor updates or block-entity data.
