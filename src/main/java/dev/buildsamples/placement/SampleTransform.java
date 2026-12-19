package dev.buildsamples.placement;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

public record SampleTransform(Rotation rotation, Mirror mirror) {
    public static final SampleTransform IDENTITY = new SampleTransform(Rotation.NONE, Mirror.NONE);

    public BlockPos offset(BlockPos pos) {
        return StructureTemplate.transform(pos, mirror, rotation, BlockPos.ZERO);
    }

    public BlockState state(BlockState state) {
        return state.mirror(mirror).rotate(rotation);
    }
}
