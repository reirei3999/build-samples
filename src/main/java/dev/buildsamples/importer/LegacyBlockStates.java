package dev.buildsamples.importer;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

final class LegacyBlockStates {
    private static final String[] WOOD = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak"};
    private static final String[] COLORS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
            "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static final Direction[] STAIR_FACING = {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};

    private LegacyBlockStates() {}

    static BlockState get(int key) {
        int id = key >>> 4;
        int data = key & 15;
        return switch (id) {
            case 1 -> block(variant(data, "stone", "granite", "polished_granite", "diorite", "polished_diorite",
                    "andesite", "polished_andesite"));
            case 2 -> block("grass_block");
            case 3 -> block(variant(data, "dirt", "coarse_dirt", "podzol"));
            case 4 -> block("cobblestone");
            case 5 -> block(variant(data, WOOD) + "_planks");
            case 7 -> block("bedrock");
            case 12 -> block(data == 1 ? "red_sand" : "sand");
            case 13 -> block("gravel");
            case 17 -> log(data, data & 3);
            case 20 -> block("glass");
            case 22 -> block("lapis_block");
            case 24 -> block(variant(data, "sandstone", "chiseled_sandstone", "cut_sandstone"));
            case 35 -> block(COLORS[data] + "_wool");
            case 41 -> block("gold_block");
            case 42 -> block("iron_block");
            case 43, 44 -> stoneSlab(data, id == 43);
            case 45 -> block("bricks");
            case 47 -> block("bookshelf");
            case 48 -> block("mossy_cobblestone");
            case 49 -> block("obsidian");
            case 50 -> torch(data, false);
            case 53 -> stairs("oak", data);
            case 57 -> block("diamond_block");
            case 67 -> stairs("cobblestone", data);
            case 75, 76 -> torch(data, true).setValue(BlockStateProperties.LIT, id == 76);
            case 79 -> block("ice");
            case 80 -> block("snow_block");
            case 85 -> block("oak_fence");
            case 86 -> block("carved_pumpkin");
            case 87 -> block("netherrack");
            case 88 -> block("soul_sand");
            case 89 -> block("glowstone");
            case 91 -> block("jack_o_lantern");
            case 95 -> block(COLORS[data] + "_stained_glass");
            case 98 -> block(variant(data, "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks",
                    "chiseled_stone_bricks"));
            case 101 -> block("iron_bars");
            case 102 -> block("glass_pane");
            case 107 -> block("oak_fence_gate");
            case 108 -> stairs("brick", data);
            case 109 -> stairs("stone_brick", data);
            case 112 -> block("nether_bricks");
            case 113 -> block("nether_brick_fence");
            case 114 -> stairs("nether_brick", data);
            case 121 -> block("end_stone");
            case 123, 124 -> block("redstone_lamp").setValue(BlockStateProperties.LIT, id == 124);
            case 125, 126 -> slab(variant(data & 7, WOOD), data, id == 125);
            case 128 -> stairs("sandstone", data);
            case 133 -> block("emerald_block");
            case 134, 135, 136 -> stairs(WOOD[id - 133], data);
            case 139 -> block(data == 1 ? "mossy_cobblestone_wall" : "cobblestone_wall");
            case 152 -> block("redstone_block");
            case 155 -> quartz(data);
            case 156 -> stairs("quartz", data);
            case 159 -> block(COLORS[data] + "_terracotta");
            case 160 -> block(COLORS[data] + "_stained_glass_pane");
            case 162 -> log(data, 4 + (data & 1));
            case 163, 164 -> stairs(WOOD[id - 159], data);
            case 168 -> block(variant(data, "prismarine", "prismarine_bricks", "dark_prismarine"));
            case 169 -> block("sea_lantern");
            case 170 -> block("hay_block").setValue(BlockStateProperties.AXIS, axis(data));
            case 171 -> block(COLORS[data] + "_carpet");
            case 172 -> block("terracotta");
            case 173 -> block("coal_block");
            case 174 -> block("packed_ice");
            case 179 -> block(variant(data, "red_sandstone", "chiseled_red_sandstone", "cut_red_sandstone"));
            case 180 -> stairs("red_sandstone", data);
            case 181, 182 -> data == 8 && id == 181 ? block("smooth_red_sandstone")
                    : slab("red_sandstone", data, id == 181);
            case 183, 184, 185, 186, 187 -> block(WOOD[id - 182] + "_fence_gate");
            case 188, 189, 190, 191, 192 -> block(WOOD[id - 187] + "_fence");
            case 201 -> block("purpur_block");
            case 202 -> block("purpur_pillar").setValue(BlockStateProperties.AXIS, axis(data));
            case 203 -> stairs("purpur", data);
            case 204, 205 -> slab("purpur", data, id == 204);
            case 206 -> block("end_stone_bricks");
            case 215 -> block("red_nether_bricks");
            case 251 -> block(COLORS[data] + "_concrete");
            case 252 -> block(COLORS[data] + "_concrete_powder");
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(name))
                .orElseThrow(() -> new IllegalStateException("Missing legacy block mapping target: " + name))
                .defaultBlockState();
    }

    private static String variant(int data, String... names) {
        return data < names.length ? names[data] : names[0];
    }

    private static BlockState log(int data, int wood) {
        return (data & 12) == 12 ? block(WOOD[wood] + "_wood")
                : block(WOOD[wood] + "_log").setValue(BlockStateProperties.AXIS, axis(data));
    }

    private static Direction.Axis axis(int data) {
        return switch (data & 12) {
            case 4 -> Direction.Axis.X;
            case 8 -> Direction.Axis.Z;
            default -> Direction.Axis.Y;
        };
    }

    private static BlockState quartz(int data) {
        return switch (data) {
            case 1 -> block("chiseled_quartz_block");
            case 2 -> block("quartz_pillar");
            case 3 -> block("quartz_pillar").setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            case 4 -> block("quartz_pillar").setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
            default -> block("quartz_block");
        };
    }

    private static BlockState stairs(String material, int data) {
        return block(material + "_stairs")
                .setValue(BlockStateProperties.HORIZONTAL_FACING, STAIR_FACING[data & 3])
                .setValue(BlockStateProperties.HALF, (data & 4) == 0 ? Half.BOTTOM : Half.TOP);
    }

    private static BlockState stoneSlab(int data, boolean doubleSlab) {
        return switch (doubleSlab ? data : -1) {
            case 8 -> block("smooth_stone");
            case 9 -> block("smooth_sandstone");
            case 15 -> block("smooth_quartz");
            default -> slab(variant(data & 7, "smooth_stone", "sandstone", "petrified_oak", "cobblestone", "brick",
                    "stone_brick", "nether_brick", "quartz"), data, doubleSlab);
        };
    }

    private static BlockState slab(String material, int data, boolean doubleSlab) {
        return block(material + "_slab").setValue(BlockStateProperties.SLAB_TYPE,
                doubleSlab ? SlabType.DOUBLE : (data & 8) == 0 ? SlabType.BOTTOM : SlabType.TOP);
    }

    private static BlockState torch(int data, boolean redstone) {
        String prefix = redstone ? "redstone_" : "";
        return data >= 1 && data <= 4 ? block(prefix + "wall_torch")
                .setValue(BlockStateProperties.HORIZONTAL_FACING, STAIR_FACING[data - 1])
                : block(prefix + "torch");
    }
}
