package dev.buildsamples.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public record CaptureSelection(BlockPos pos1, BlockPos pos2) {
    static BlockPos targetBlockOrFeet(HitResult hit, BlockPos feet) {
        if (hit instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
            return blockHit.getBlockPos();
        }
        return feet;
    }

    public BlockPos min() {
        return new BlockPos(Math.min(pos1.getX(), pos2.getX()), Math.min(pos1.getY(), pos2.getY()),
                Math.min(pos1.getZ(), pos2.getZ()));
    }

    public BlockPos max() {
        return new BlockPos(Math.max(pos1.getX(), pos2.getX()), Math.max(pos1.getY(), pos2.getY()),
                Math.max(pos1.getZ(), pos2.getZ()));
    }

    public String dimensions() {
        return size(Direction.Axis.X) + "x" + size(Direction.Axis.Y) + "x" + size(Direction.Axis.Z);
    }

    public long volume() {
        return size(Direction.Axis.X) * size(Direction.Axis.Y) * size(Direction.Axis.Z);
    }

    private long size(Direction.Axis axis) {
        return Math.abs((long) pos1.get(axis) - pos2.get(axis)) + 1;
    }

    CaptureSelection nudge(Direction face, boolean expand) {
        int a = pos1.get(face.getAxis());
        int b = pos2.get(face.getAxis());
        if (!expand && a == b) {
            return this;
        }
        boolean movePos1 = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? a > b : a < b;
        Direction step = expand ? face : face.getOpposite();
        return movePos1 ? new CaptureSelection(pos1.relative(step), pos2)
                : new CaptureSelection(pos1, pos2.relative(step));
    }
}
