package dev.buildsamples.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.swap.MaterialPresets;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.storage.TagValueInput;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class BlockEntityDataTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void woodPresetRetainsSignTextAndWaxForCompatibleBlockEntities() {
        var registries = HolderLookup.Provider.create(Stream.empty());
        var oak = Blocks.OAK_SIGN.defaultBlockState();
        var original = new SignBlockEntity(BlockPos.ZERO, oak);
        var text = SignText.EMPTY.asMutable().setLine(0, Component.literal("Floor 1")).asImmutable();
        var tag = new CompoundTag();
        tag.put("front_text", SignText.CODEC.encodeStart(NbtOps.INSTANCE, text).getOrThrow());
        tag.putBoolean("is_waxed", true);
        original.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));

        var spruce = MaterialPresets.find("oak_to_spruce").orElseThrow().replace(oak, "").orElseThrow();
        var replacement = new SignBlockEntity(BlockPos.ZERO, spruce);
        BlockEntityData.capture(original, spruce, registries).orElseThrow().restore(replacement, registries);

        assertEquals("Floor 1", replacement.getText(SignTextSlot.FRONT).getMessages(false).getFirst().getString());
        assertTrue(replacement.isWaxed());
        assertTrue(BlockEntityData.capture(original, Blocks.CHEST.defaultBlockState(), registries).isEmpty());
    }
}
