package dev.buildsamples.client.ui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.buildsamples.client.GhostPreviewState.PreviewBlock;
import dev.buildsamples.client.GhostPreviewState.PreviewSnapshot;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;

public final class SamplePreviewRenderer extends PictureInPictureRenderer<SamplePreviewRenderer.State> {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final BlockDisplayContext BLOCK_DISPLAY = BlockDisplayContext.create();
    private final Minecraft minecraft;
    private final BlockModelResolver specialModels;
    private final BlockModelRenderState specialModelState = new BlockModelRenderState();
    private PreviewSnapshot fluidSnapshot;
    private SamplePreviewBlockView fluidView;

    private SamplePreviewRenderer(Minecraft minecraft) {
        this.minecraft = minecraft;
        this.specialModels = new BlockModelResolver(minecraft.getModelManager());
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
        minecraft.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        pose.rotate(Axis.ZP.rotationDegrees(180));
        pose.rotate(Axis.XP.rotationDegrees((float) -state.camera().pitch()));
        pose.rotate(Axis.YP.rotationDegrees((float) state.camera().yaw()));
        pose.translate(-state.centerX(), -state.centerY(), -state.centerZ());

        var camera = new CameraRenderState();
        var fluidRenderer = new FluidRenderer(minecraft.getModelManager().getFluidStateModelSet());
        if (fluidSnapshot != state.snapshot()) {
            fluidSnapshot = state.snapshot();
            fluidView = null;
        }
        var random = RandomSource.create();
        var parts = new ArrayList<BlockStateModelPart>(4);
        for (var block : state.snapshot().blocks()) {
            if (block.state().isAir()) {
                continue;
            }
            if (!block.state().getFluidState().isEmpty()) {
                submitFluid(state.snapshot(), block, pose, collector, fluidRenderer);
            }
            pose.pushPose();
            pose.translate(block.pos().getX(), block.pos().getY(), block.pos().getZ());
            boolean entityRendered = submitBlockEntity(block, pose, collector, camera);
            if (block.state().getRenderShape() == RenderShape.MODEL) {
                submitBlockModel(block, pose, collector, random, parts);
            } else if (!entityRendered && block.state().hasBlockEntity()) {
                specialModels.update(specialModelState, block.state(), BLOCK_DISPLAY);
                specialModelState.submit(pose, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
            }
            pose.popPose();
        }
    }

    private void submitBlockModel(PreviewBlock block, PoseStack pose, SubmitNodeCollector collector,
                                  RandomSource random, List<BlockStateModelPart> parts) {
        var model = minecraft.getModelManager().getBlockStateModelSet().get(block.state());
        parts.clear();
        random.setSeed(block.state().getSeed(block.pos()));
        model.collectParts(random, parts);
        if (parts.isEmpty()) {
            return;
        }
        var tintSources = minecraft.getBlockColors().getTintSources(block.state());
        var tints = new int[tintSources.size()];
        for (int i = 0; i < tints.length; i++) {
            tints[i] = tintSources.get(i).color(block.state());
        }
        var modelParts = List.copyOf(parts);
        collector.submitCustomGeometry(pose, RenderTypes.cutoutMovingBlock(),
                (blockPose, buffer) -> putQuads(blockPose, buffer, modelParts, tints, false));
        if (model.hasMaterialFlag(BakedQuad.FLAG_TRANSLUCENT)) {
            collector.submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(),
                    (blockPose, buffer) -> putQuads(blockPose, buffer, modelParts, tints, true));
        }
    }

    private boolean submitBlockEntity(PreviewBlock block, PoseStack pose, SubmitNodeCollector collector,
                                      CameraRenderState camera) {
        if (!(block.state().getBlock() instanceof EntityBlock entityBlock)) {
            return false;
        }
        var entity = entityBlock.newBlockEntity(block.pos(), block.state());
        // These renderers can extract from detached entities; other blocks use their standalone models.
        if (!(entity instanceof BannerBlockEntity || entity instanceof SignBlockEntity)) {
            return false;
        }
        var renderer = minecraft.getBlockEntityRenderDispatcher().getRenderer(entity);
        if (renderer == null) {
            return false;
        }
        var renderState = renderer.createRenderState();
        renderer.extractRenderState(entity, renderState, 0, camera.pos, null);
        renderer.submit(renderState, pose, collector, camera);
        return true;
    }

    private void submitFluid(PreviewSnapshot snapshot, PreviewBlock block, PoseStack pose,
                             SubmitNodeCollector collector, FluidRenderer renderer) {
        if (fluidView == null) {
            fluidView = new SamplePreviewBlockView(snapshot);
        }
        var view = fluidView;
        var pos = block.pos();
        var fluid = block.state().getFluidState();
        var layer = renderer.fluidModels.get(fluid).layer();
        var type = layer.translucent() ? RenderTypes.translucentMovingBlock() : RenderTypes.cutoutMovingBlock();
        pose.pushPose();
        // Vanilla tessellates into section-local coordinates.
        pose.translate(pos.getX() - SectionPos.sectionRelative(pos.getX()),
                pos.getY() - SectionPos.sectionRelative(pos.getY()), pos.getZ() - SectionPos.sectionRelative(pos.getZ()));
        collector.submitCustomGeometry(pose, type, (sectionPose, buffer) ->
                renderer.tesselate(view, pos, unused -> new FluidVertexConsumer(sectionPose, buffer), block.state(), fluid));
        pose.popPose();
    }

    private record FluidVertexConsumer(PoseStack.Pose pose, VertexConsumer buffer) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            buffer.addVertex(pose, x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            buffer.setColor(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            buffer.setColor(color);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            buffer.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            buffer.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            buffer.setLight(LightCoordsUtil.FULL_BRIGHT);
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            buffer.setUv3(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            buffer.setNormal(pose, x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            buffer.setLineWidth(width);
            return this;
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
