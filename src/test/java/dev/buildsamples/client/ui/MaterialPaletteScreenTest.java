package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.client.MaterialOverrideConfig;
import dev.buildsamples.swap.MaterialPalette;
import dev.buildsamples.swap.MaterialPaletteStore;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MaterialPaletteScreenTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void clearingTheRoofOverrideInTheEditorKeepsTheFamilyWhenSavedAndApplied() {
        var palette = MaterialPalette.parseSpec("town", "roof=minecraft:iron_block roof_family=dark_oak");
        var draft = new MaterialPaletteScreen.RoofDraft(palette.roof(), palette.roofFamily());
        assertEquals("minecraft:iron_block", draft.target());
        draft = draft.withCycledTarget(SampleBrowserScreen.cycleOption(List.of("spruce", "dark_oak"), draft.target()));
        assertNull(draft.override());
        assertEquals("dark_oak", draft.target());

        var edited = new MaterialPalette(palette.id(), palette.displayName(), palette.themePreset(), palette.wood(),
                palette.stone(), palette.wall(), draft.override(), palette.frame(), palette.trim(), palette.floor(),
                palette.glass(), palette.foliage(), palette.extraRoles(), palette.customRules(), palette.weathering(),
                palette.seedMode(), draft.family());
        var loaded = MaterialPaletteStore.fromJson(MaterialPaletteStore.toJson(edited), edited.id());
        var config = new MaterialOverrideConfig();
        config.applyPalette(loaded);
        var cell = new BuildingSample.Cell(BlockPos.ZERO, Blocks.SPRUCE_STAIRS.defaultBlockState(), "roof");
        var sample = new BuildingSample(Identifier.parse("build_samples:town"), BuildingSample.Category.ROOF,
                List.of(cell));
        var rules = ReplacementParser.parse(config.buildRuleTokens(sample), sample, null);
        assertSame(Blocks.DARK_OAK_STAIRS, Replacement.apply(rules, cell).getBlock());
    }
}
