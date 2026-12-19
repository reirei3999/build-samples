package dev.buildsamples.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

public final class GhostPreviewRenderer {
    private static final int MAX_RENDERED_BLOCKS = 2_048;
    private static final int[] EMPTY_TINTS = new int[0];
    private static final int COLOR_PREVIEW_ACTIVE = 0xFF38D9FF;
    private static final int COLOR_PREVIEW_LOCKED = 0xFFFFC83D;
    private static final int COLOR_ORIGIN_MARKER = 0xFFFFFFFF;
    private static final int COLOR_OVERLAP = 0xFFFF5252;
    private static final int COLOR_CAPTURE_BOX = 0xFF4ADE80;
    private static final int COLOR_CAPTURE_POS1 = 0xFF22D3EE;

    private GhostPreviewRenderer() {}

    public static void register() {
        LevelRenderEvents.COLLECT_SUBMITS.register(GhostPreviewRenderer::onCollectSubmits);
    }

    private static void onCollectSubmits(LevelRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        var state = GhostPreviewState.get();
        var camera = context.levelState().cameraRenderState;
        if (camera == null || camera.pos == null) {
            return;
        }
        Vec3 camPos = camera.pos;
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();

        if (state.isPreviewActive()) {
            renderGhostPreview(mc, state, camPos, poseStack, collector);
        }
        if (state.capturePos1() != null) {
            renderCaptureSelection(state, camPos, poseStack, collector);
        }
    }

    private static void renderGhostPreview(Minecraft mc, GhostPreviewState state, Vec3 camPos,
                                           PoseStack poseStack, SubmitNodeCollector collector) {
        BlockPos hitBlock = null;
        var hitFace = (net.minecraft.core.Direction) null;
        if (mc.hitResult instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
            hitBlock = blockHit.getBlockPos();
            hitFace = blockHit.getDirection();
        }
        BlockPos origin = state.computeOrigin(mc.player.getEyePosition(), mc.player.getLookAngle(), hitBlock, hitFace);
        var batch = state.placementMode() == GhostPreviewState.PlacementMode.SINGLE
                ? null : state.resolveBatchForRender(origin, mc.level);
        if (batch == null && state.placementMode() != GhostPreviewState.PlacementMode.SINGLE) {
            state.setOverlapCount(0);
            return;
        }
        var snapshot = batch == null ? state.resolve(origin, mc.level.registryAccess()) : batch.snapshot();
        var blocks = snapshot.blocks();
        if (blocks.isEmpty()) {
            state.setOverlapCount(0);
            return;
        }

        var modelSet = mc.getModelManager().getBlockStateModelSet();
        var random = RandomSource.create(42L);
        var partsBuffer = new ArrayList<BlockStateModelPart>(4);
        var layerMode = state.layerMode();
        int layerY = origin.getY() + state.layerY();
        int overlapCount = 0;
        int rendered = 0;
        int eligible = 0;
        int renderStride = batch == null ? 1 : Math.max(1, Math.ceilDiv((int) blocks.stream()
                .filter(block -> layerMode.includes(block.pos().getY(), layerY)).count(), MAX_RENDERED_BLOCKS));
        for (var previewBlock : blocks) {
            var pos = previewBlock.pos();
            boolean overlap = (batch != null && batch.overlaps().contains(pos))
                    || previewBlock.overwrites(mc.level.getBlockState(pos));
            if (overlap) {
                overlapCount++;
            }
            if (rendered >= MAX_RENDERED_BLOCKS || !layerMode.includes(pos.getY(), layerY)
                    || eligible++ % renderStride != 0) {
                continue;
            }
            rendered++;
            if (overlap) {
                submitBoxOutline(poseStack, collector, camPos, new AABB(
                        pos.getX() - 0.03, pos.getY() - 0.03, pos.getZ() - 0.03,
                        pos.getX() + 1.03, pos.getY() + 1.03, pos.getZ() + 1.03), COLOR_OVERLAP);
            }
            BlockStateModel model = modelSet.get(previewBlock.state());
            partsBuffer.clear();
            random.setSeed(previewBlock.pos().asLong());
            model.collectParts(random, partsBuffer);
            if (partsBuffer.isEmpty()) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(
                    previewBlock.pos().getX() - camPos.x + 0.002,
                    previewBlock.pos().getY() - camPos.y + 0.002,
                    previewBlock.pos().getZ() - camPos.z + 0.002);
            poseStack.scale(0.996f, 0.996f, 0.996f);
            collector.submitBlockModel(
                    poseStack,
                    RenderTypes.translucentMovingBlock(),
                    List.copyOf(partsBuffer),
                    EMPTY_TINTS,
                    LightCoordsUtil.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    0);
            poseStack.popPose();
        }
        state.setOverlapCount(overlapCount);
        if (batch != null && renderStride > 1) {
            for (BlockPos anchor : batch.anchors()) {
                if (layerMode == PreviewLayerMode.ALL) {
                    submitBoxOutline(poseStack, collector, camPos, new AABB(
                            anchor.getX(), anchor.getY(), anchor.getZ(),
                            anchor.getX() + 1, anchor.getY() + 1, anchor.getZ() + 1), COLOR_ORIGIN_MARKER);
                }
            }
        }

        var bounds = snapshot.bounds();
        if (bounds != null) {
            int outlineColor = state.isLocked() ? COLOR_PREVIEW_LOCKED : COLOR_PREVIEW_ACTIVE;
            int minY = layerMode == PreviewLayerMode.SINGLE ? layerY : bounds.min().getY();
            int maxY = layerMode == PreviewLayerMode.ALL ? bounds.max().getY() : layerY;
            AABB box = new AABB(
                    bounds.min().getX() - 0.01, minY - 0.01, bounds.min().getZ() - 0.01,
                    bounds.max().getX() + 1.01, maxY + 1.01, bounds.max().getZ() + 1.01);
            submitBoxOutline(poseStack, collector, camPos, box, outlineColor);

            AABB originBox = new AABB(
                    origin.getX() - 0.02, origin.getY() - 0.02, origin.getZ() - 0.02,
                    origin.getX() + 1.02, origin.getY() + 1.02, origin.getZ() + 1.02);
            submitBoxOutline(poseStack, collector, camPos, originBox, COLOR_ORIGIN_MARKER);
        }
    }

    private static void renderCaptureSelection(GhostPreviewState state, Vec3 camPos,
                                               PoseStack poseStack, SubmitNodeCollector collector) {
        BlockPos p1 = state.capturePos1();
        BlockPos p2 = state.capturePos2();
        if (p2 == null) {
            AABB single = new AABB(
                    p1.getX() - 0.02, p1.getY() - 0.02, p1.getZ() - 0.02,
                    p1.getX() + 1.02, p1.getY() + 1.02, p1.getZ() + 1.02);
            submitBoxOutline(poseStack, collector, camPos, single, COLOR_CAPTURE_POS1);
            return;
        }
        int minX = Math.min(p1.getX(), p2.getX());
        int minY = Math.min(p1.getY(), p2.getY());
        int minZ = Math.min(p1.getZ(), p2.getZ());
        int maxX = Math.max(p1.getX(), p2.getX());
        int maxY = Math.max(p1.getY(), p2.getY());
        int maxZ = Math.max(p1.getZ(), p2.getZ());
        AABB regionBox = new AABB(
                minX - 0.02, minY - 0.02, minZ - 0.02,
                maxX + 1.02, maxY + 1.02, maxZ + 1.02);
        submitBoxOutline(poseStack, collector, camPos, regionBox, COLOR_CAPTURE_BOX);
    }

    private static void submitBoxOutline(PoseStack poseStack, SubmitNodeCollector collector, Vec3 camPos,
                                         AABB worldBox, int argbColor) {
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        collector.submitShapeOutline(poseStack, Shapes.create(worldBox), RenderTypes.LINES, argbColor, 2.0f, false);
        poseStack.popPose();
    }
}
