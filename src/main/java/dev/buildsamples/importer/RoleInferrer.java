package dev.buildsamples.importer;

import dev.buildsamples.api.BuildingSample.Category;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

final class RoleInferrer {
    private static final Set<String> LIGHTS = Set.of(
            "glowstone", "sea_lantern", "shroomlight", "redstone_lamp", "jack_o_lantern", "end_rod",
            "ochre_froglight", "verdant_froglight", "pearlescent_froglight");

    private RoleInferrer() {}

    static String infer(BlockState state, BlockPos pos, int maxX, int maxY, int maxZ, Category category) {
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (LIGHTS.contains(name) || name.endsWith("lantern") || name.endsWith("torch")
                || name.endsWith("candle") || name.endsWith("_candle_cake")) {
            return "light";
        }
        if (name.equals("glass") || name.equals("glass_pane") || name.endsWith("_glass")
                || name.endsWith("_glass_pane") || name.equals("iron_bars")) {
            return "window";
        }
        if (name.endsWith("_log") || name.endsWith("_wood") || name.endsWith("_pillar")
                || name.endsWith("_stem") || name.endsWith("_hyphae")) {
            return "frame";
        }
        boolean slab = name.endsWith("_slab");
        if ((slab || name.endsWith("_stairs"))
                && (category == Category.ROOF || (category != Category.FLOOR && maxY >= 2 && pos.getY() * 2 >= maxY))) {
            return "roof";
        }
        if (category == Category.FLOOR && pos.getY() == 0) {
            return "floor";
        }
        if (slab || name.endsWith("_fence") || name.endsWith("_fence_gate") || name.endsWith("_wall")
                || name.endsWith("_trapdoor") || name.endsWith("_button") || name.endsWith("_pressure_plate")) {
            return "trim";
        }
        if (maxY >= 1 && pos.getY() == 0 && pos.getX() > 0 && pos.getX() < maxX
                && pos.getZ() > 0 && pos.getZ() < maxZ) {
            return "floor";
        }
        return category == Category.ROOF || category == Category.FLOOR ? category.defaultRole() : "wall";
    }
}
