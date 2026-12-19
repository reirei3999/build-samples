package dev.buildsamples.client.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.buildsamples.client.GhostPreviewState.PreviewSnapshot;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;

public final class SamplePreviewRenderer extends PictureInPictureRenderer<SamplePreviewRenderer.State> {
    private static final Direction[] DIRECTIONS = Direction.values();
    private final Minecraft minecraft;

    private SamplePreviewRenderer(Minecraft minecraft) {
        this.minecraft = minecraft;
    }

    public static void register() {
        PictureInPictureRendererRegistry.register(context -> new SamplePreviewRenderer(context.minecraft()));
    }

    static void extract(GuiGraphicsExtractor graphics, ScreenRectangle viewport, PreviewSnapshot snapshot,
                        SamplePreviewCamera camera) {
        var bounds = snapshot.bounds();
        if (bounds == null) {
            return;
        }
        var min = bounds.min();
        var max = bounds.max();
        double sizeX = max.getX() - min.getX() + 1.0;
        double sizeY = max.getY() - min.getY() + 1.0;
        double sizeZ = max.getZ() - min.getZ() + 1.0;
        graphics.guiRenderState.addPicturesInPictureState(new State(
                viewport.left(), viewport.top(), viewport.right(), viewport.bottom(),
                camera.fitScale(viewport.width(), viewport.height(), sizeX, sizeY, sizeZ),
                viewport, snapshot, camera, min.getX() + sizeX / 2, min.getY() + sizeY / 2, min.getZ() + sizeZ / 2));
    }

    @Override
    public Class<State> getRenderStateClass() {
        return State.class;
    }

    @Override
    protected void renderToTexture(State state, PoseStack pose, SubmitNodeCollector collector) {
        pose.rotate(Axis.ZP.rotationDegrees(180));
        pose.rotate(Axis.XP.rotationDegrees((float) -state.camera().pitch()));
        pose.rotate(Axis.YP.rotationDegrees((float) state.camera().yaw()));
        pose.translate(-state.centerX(), -state.centerY(), -state.centerZ());

        var models = minecraft.getModelManager().getBlockStateModelSet();
        var blockColors = minecraft.getBlockColors();
        var random = RandomSource.create();
        var parts = new ArrayList<BlockStateModelPart>(4);
        for (var block : state.snapshot().blocks()) {
            if (block.state().isAir()) {
                continue;
            }
            var model = models.get(block.state());
            parts.clear();
            random.setSeed(block.state().getSeed(block.pos()));
            model.collectParts(random, parts);
            if (parts.isEmpty()) {
                continue;
            }
            var tintSources = blockColors.getTintSources(block.state());
            var tints = new int[tintSources.size()];
            for (int i = 0; i < tints.length; i++) {
                tints[i] = tintSources.get(i).color(block.state());
            }
            pose.pushPose();
            pose.translate(block.pos().getX(), block.pos().getY(), block.pos().getZ());
            var modelParts = List.copyOf(parts);
            collector.submitCustomGeometry(pose, RenderTypes.cutoutMovingBlock(),
                    (blockPose, buffer) -> putQuads(blockPose, buffer, modelParts, tints, false));
            if (model.hasMaterialFlag(BakedQuad.FLAG_TRANSLUCENT)) {
                collector.submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(),
                        (blockPose, buffer) -> putQuads(blockPose, buffer, modelParts, tints, true));
            }
            pose.popPose();
        }
    }

    private static void putQuads(PoseStack.Pose pose, VertexConsumer buffer, List<BlockStateModelPart> parts,
                                 int[] tints, boolean translucent) {
        var instance = new QuadInstance();
        instance.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
        instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
        for (var part : parts) {
            for (var direction : DIRECTIONS) {
                putFace(pose, buffer, part.getQuads(direction), instance, tints, translucent);
            }
            putFace(pose, buffer, part.getQuads(null), instance, tints, translucent);
        }
    }

    private static void putFace(PoseStack.Pose pose, VertexConsumer buffer, List<BakedQuad> quads,
                                QuadInstance instance, int[] tints, boolean translucent) {
        for (var quad : quads) {
            var material = quad.materialInfo();
            if (material.layer().translucent() != translucent) {
                continue;
            }
            int index = material.tintIndex();
            int tint = index >= 0 && index < tints.length ? tints[index] : 0xFFFFFFFF;
            float shade = switch (quad.direction()) {
                case UP -> 1.0f;
                case DOWN -> 0.55f;
                case NORTH, SOUTH -> 0.82f;
                case EAST, WEST -> 0.68f;
            };
            instance.setColor(ARGB.scaleRGB(tint, shade));
            buffer.putBakedQuad(pose, quad, instance);
        }
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height / 2.0f;
    }

    @Override
    protected String getTextureLabel() {
        return "sample preview";
    }

    record State(int x0, int y0, int x1, int y1, float scale, ScreenRectangle bounds,
                 PreviewSnapshot snapshot, SamplePreviewCamera camera, double centerX, double centerY,
                 double centerZ) implements PictureInPictureRenderState {
        @Override
        public ScreenRectangle scissorArea() {
            return bounds;
        }
    }
}
