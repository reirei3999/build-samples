package dev.buildsamples.placement;

import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

record BlockEntityData(BlockEntityType<?> type, CompoundTag tag) {
    static Optional<BlockEntityData> capture(BlockEntity source, BlockState target, HolderLookup.Provider registries) {
        if (source == null || !target.hasBlockEntity() || !source.isValidBlockState(target)) {
            return Optional.empty();
        }
        return Optional.of(new BlockEntityData(source.getType(), source.saveWithoutMetadata(registries)));
    }

    void restore(BlockEntity target, HolderLookup.Provider registries) {
        if (target != null && target.getType() == type) {
            target.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));
        }
    }
}
