package dev.buildsamples.client;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.network.BuildSamplesPayloads.RepeatPlacePayload;
import dev.buildsamples.network.BuildSamplesPayloads.ScatterPlacePayload;
import dev.buildsamples.placement.BatchPlacement;
import dev.buildsamples.placement.GroundSurface;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.placement.PlacementInstance;
import dev.buildsamples.placement.RepeatPlacement;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.placement.ScatterPlacement;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class GhostPreviewState {
    public enum PlacementMode { SINGLE, LINE, PLANE, SCATTER }

    public enum ScatterGroup { SELECTED, CATEGORY, KEYWORD, FAVORITES }

    public static final double MIN_DISTANCE = 3.0;
    public static final double MAX_DISTANCE = 32.0;
    private static final int[] GRID_SNAPS = {1, 2, 4, 8};

    private static final GhostPreviewState INSTANCE = new GhostPreviewState();

    private BuildingSample selectedSample;
    private Draft composition;
    private boolean previewActive;
    private Rotation rotation = Rotation.NONE;
    private Mirror mirror = Mirror.NONE;
    private int gridSnapIndex = 0;
    private double distance = 8.0;
    private int yOffset = 0;
    private BlockPos lockedOrigin;
    private BlockPos lastComputedOrigin = BlockPos.ZERO;
    private PreviewLayerMode layerMode = PreviewLayerMode.ALL;
    private int layerY;
    private int minLayerY;
    private int maxLayerY;
    private int overlapCount;
    private final MaterialOverrideConfig materials = new MaterialOverrideConfig();
    private PlacementMode placementMode = PlacementMode.SINGLE;
    private RepeatPlacement.Settings repeatSettings = new RepeatPlacement.Settings(Direction.EAST, 5, 1, 0, 0);
    private ScatterPlacement.Settings scatterSettings = new ScatterPlacement.Settings(10, 8, 3, true, false, true, 0);
    private ScatterGroup scatterGroup = ScatterGroup.SELECTED;
    private String scatterKeyword = "";
    private List<BuildingSample> scatterCandidates = List.of();
    private BatchPreview cachedBatch;
    private List<PlacementInstance> cachedInstances = List.of();
    private String batchError;
    private CustomPacketPayload renderedPlacement;
    private Level renderedLevel;
    private BlockPos renderedOrigin;
    private long renderedTerrainTick;

    private BlockPos capturePos1;
    private BlockPos capturePos2;
    private ResourceKey<Level> captureDimension;

    // Cached preview geometry
    private BuildingSample cachedSample;
    private BlockPos cachedOrigin;
    private Rotation cachedRotation;
    private Mirror cachedMirror;
    private List<String> cachedRuleTokens = List.of();
    private List<PreviewBlock> cachedBlocks = List.of();
    private Bounds cachedBounds;

    GhostPreviewState() {}

    public static GhostPreviewState get() {
        return INSTANCE;
    }

    public BuildingSample selectedSample() {
        return selectedSample;
    }

    public void selectSample(BuildingSample sample, boolean activatePreview) {
        selectComposition(sample, null, activatePreview);
    }

    public boolean restoreBrowserSelection(BuildingSample sample) {
        if (composition != null && isPreviewActive()) {
            return false;
        }
        if (selectedSample != sample) {
            cancelPreview();
            selectSample(sample, false);
        }
        return true;
    }

    public Draft composition() {
        return composition;
    }

    public void selectComposition(BuildingSample sample, Draft draft, boolean activatePreview) {
        this.composition = draft;
        this.selectedSample = sample;
        this.placementMode = PlacementMode.SINGLE;
        this.scatterCandidates = List.of();
        this.lockedOrigin = null;
        updateLayerRange();
        layerY = minLayerY;
        if (activatePreview && sample != null) {
            this.previewActive = true;
        }
        invalidateCache();
    }

    public void refreshSample(BuildingSample updated) {
        if (updated == null) {
            return;
        }
        this.selectedSample = updated;
        updateLayerRange();
        invalidateCache();
    }

    public boolean isPreviewActive() {
        return previewActive && selectedSample != null;
    }

    public void setPreviewActive(boolean active) {
        this.previewActive = active && selectedSample != null;
        if (!this.previewActive) {
            this.lockedOrigin = null;
        }
    }

    public void cancelPreview() {
        this.previewActive = false;
        this.lockedOrigin = null;
        invalidateCache();
    }

    public PlacementMode placementMode() {
        return placementMode;
    }

    public RepeatPlacement.Settings repeatSettings() {
        return repeatSettings;
    }

    public ScatterPlacement.Settings scatterSettings() {
        return scatterSettings;
    }

    public ScatterGroup scatterGroup() {
        return scatterGroup;
    }

    public String scatterKeyword() {
        return scatterKeyword;
    }

    public void startSingle() {
        placementMode = PlacementMode.SINGLE;
        updateLayerRange();
        invalidateCache();
        setPreviewActive(true);
    }

    public void startRepeat(PlacementMode mode, RepeatPlacement.Settings settings) {
        if (mode != PlacementMode.LINE && mode != PlacementMode.PLANE) {
            throw new IllegalArgumentException("Expected Line or Plane");
        }
        placementMode = mode;
        repeatSettings = settings;
        beginBatch();
    }

    public void startScatter(ScatterGroup group, String keyword, List<BuildingSample> candidates,
                             ScatterPlacement.Settings settings) {
        placementMode = PlacementMode.SCATTER;
        scatterGroup = group;
        scatterKeyword = keyword;
        scatterCandidates = List.copyOf(candidates);
        scatterSettings = settings;
        beginBatch();
    }

    private void beginBatch() {
        lockedOrigin = null;
        updateLayerRange();
        layerY = minLayerY;
        invalidateCache();
        setPreviewActive(true);
    }

    void refreshScatterCandidates(List<BuildingSample> samples) {
        if (placementMode != PlacementMode.SCATTER) {
            return;
        }
        var byId = new HashMap<Identifier, BuildingSample>();
        samples.forEach(sample -> byId.put(sample.id(), sample));
        var updated = scatterCandidates.stream().map(sample -> byId.get(sample.id())).toList();
        scatterCandidates = updated.stream().anyMatch(sample -> sample == null) ? List.of() : updated;
        invalidateCache();
    }

    public Rotation rotation() {
        return rotation;
    }

    public void rotateClockwise() {
        rotation = rotation.getRotated(Rotation.CLOCKWISE_90);
        invalidateCache();
    }

    public void rotateCounterClockwise() {
        rotation = rotation.getRotated(Rotation.COUNTERCLOCKWISE_90);
        invalidateCache();
    }

    public Mirror mirror() {
        return mirror;
    }

    public void cycleMirror() {
        mirror = switch (mirror) {
            case NONE -> Mirror.FRONT_BACK;
            case FRONT_BACK -> Mirror.LEFT_RIGHT;
            case LEFT_RIGHT -> Mirror.NONE;
        };
        invalidateCache();
    }

    public int gridSnap() {
        return GRID_SNAPS[gridSnapIndex];
    }

    public void cycleGridSnap() {
        gridSnapIndex = (gridSnapIndex + 1) % GRID_SNAPS.length;
    }

    public double distance() {
        return distance;
    }

    public void adjustDistance(double delta) {
        distance = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, distance + delta));
    }

    public int yOffset() {
        return yOffset;
    }

    public void nudgeY(int delta) {
        int nextOffset = Math.clamp(yOffset + delta, -32, 32);
        if (lockedOrigin != null) {
            lockedOrigin = lockedOrigin.offset(0, nextOffset - yOffset, 0);
        }
        yOffset = nextOffset;
    }

    void nudgeHorizontal(Direction direction) {
        if (lockedOrigin != null && direction.getStepY() == 0) {
            lockedOrigin = lockedOrigin.relative(direction);
        }
    }

    PreviewLayerMode layerMode() {
        return layerMode;
    }

    int layerY() {
        return layerY;
    }

    void cycleLayerMode() {
        layerMode = layerMode.next();
    }

    void adjustLayer(int delta) {
        layerY = Math.clamp(layerY + delta, minLayerY, maxLayerY);
    }

    int overlapCount() {
        return overlapCount;
    }

    void setOverlapCount(int count) {
        overlapCount = count;
    }

    private void updateLayerRange() {
        minLayerY = maxLayerY = 0;
        if (selectedSample != null && !selectedSample.cells().isEmpty()) {
            minLayerY = Integer.MAX_VALUE;
            maxLayerY = Integer.MIN_VALUE;
            for (var cell : selectedSample.cells()) {
                int y = cell.offset().getY();
                minLayerY = Math.min(minLayerY, y);
                maxLayerY = Math.max(maxLayerY, y);
            }
        }
        layerY = Math.clamp(layerY, minLayerY, maxLayerY);
    }

    public void resetTransform() {
        rotation = Rotation.NONE;
        mirror = Mirror.NONE;
        yOffset = 0;
        lockedOrigin = null;
        invalidateCache();
    }

    public boolean isLocked() {
        return lockedOrigin != null;
    }

    public void toggleLock() {
        if (lockedOrigin != null) {
            lockedOrigin = null;
        } else if (lastComputedOrigin != null) {
            lockedOrigin = lastComputedOrigin.immutable();
        }
    }

    public MaterialOverrideConfig materials() {
        return materials;
    }

    public void advanceVariationAfterPlacement() {
        if (materials.weatheringMode().isEnabled()
                && materials.variationSeedMode() == dev.buildsamples.swap.VariationSeedMode.PER_PLACEMENT) {
            materials.advanceVariationSeed();
            invalidateCache();
        }
    }

    public SampleTransform transform() {
        return new SampleTransform(rotation, mirror);
    }

    public BlockPos lastComputedOrigin() {
        return lastComputedOrigin;
    }

    public BlockPos capturePos1() {
        return capturePos1;
    }

    public BlockPos capturePos2() {
        return capturePos2;
    }

    public CaptureSelection captureSelection() {
        return capturePos1 == null || capturePos2 == null ? null : new CaptureSelection(capturePos1, capturePos2);
    }

    public void nudgeCaptureSelection(Direction face, boolean expand) {
        var selection = captureSelection();
        if (selection != null) {
            var adjusted = selection.nudge(face, expand);
            capturePos1 = adjusted.pos1();
            capturePos2 = adjusted.pos2();
        }
    }

    public ResourceKey<Level> captureDimension() {
        return captureDimension;
    }

    public void ensureCaptureDimension(ResourceKey<Level> currentDimension) {
        if (captureDimension != null && currentDimension != null && !captureDimension.equals(currentDimension)) {
            clearCaptureSelection();
        }
    }

    public void setCapturePos1(BlockPos pos) {
        setCapturePos1(pos, captureDimension);
    }

    public void setCapturePos1(BlockPos pos, ResourceKey<Level> dimension) {
        if (dimension != null && captureDimension != null && !captureDimension.equals(dimension)) {
            capturePos2 = null;
        }
        this.capturePos1 = pos == null ? null : pos.immutable();
        this.captureDimension = pos == null && capturePos2 == null ? null : dimension;
    }

    public void setCapturePos2(BlockPos pos) {
        setCapturePos2(pos, captureDimension);
    }

    public void setCapturePos2(BlockPos pos, ResourceKey<Level> dimension) {
        if (dimension != null && captureDimension != null && !captureDimension.equals(dimension)) {
            capturePos1 = null;
        }
        this.capturePos2 = pos == null ? null : pos.immutable();
        this.captureDimension = pos == null && capturePos1 == null ? null : dimension;
    }

    public void clearCaptureSelection() {
        this.capturePos1 = null;
        this.capturePos2 = null;
        this.captureDimension = null;
    }

    public int cycleCaptureCorner(BlockPos pos) {
        return cycleCaptureCorner(pos, captureDimension);
    }

    public int cycleCaptureCorner(BlockPos pos, ResourceKey<Level> dimension) {
        if (capturePos1 == null || capturePos2 != null
                || (dimension != null && captureDimension != null && !captureDimension.equals(dimension))) {
            capturePos1 = pos.immutable();
            capturePos2 = null;
            captureDimension = dimension;
            return 1;
        }
        capturePos2 = pos.immutable();
        if (dimension != null) {
            captureDimension = dimension;
        }
        return 2;
    }

    public BlockPos computeOrigin(Vec3 eyePos, Vec3 lookDir, BlockPos hitBlock, Direction hitFace) {
        BlockPos raw;
        if (lockedOrigin != null) {
            raw = lockedOrigin;
        } else if (hitBlock != null && hitFace != null) {
            raw = hitBlock.relative(hitFace);
        } else {
            Vec3 projected = eyePos.add(lookDir.normalize().scale(distance));
            raw = BlockPos.containing(projected.x, projected.y, projected.z);
        }
        int snap = gridSnap();
        int x = lockedOrigin != null ? raw.getX() : snapCoord(raw.getX(), snap);
        int y = raw.getY() + (lockedOrigin != null ? 0 : yOffset);
        int z = lockedOrigin != null ? raw.getZ() : snapCoord(raw.getZ(), snap);
        lastComputedOrigin = new BlockPos(x, y, z);
        return lastComputedOrigin;
    }

    public PreviewSnapshot resolve(BlockPos origin, HolderLookup.Provider registries) {
        if (selectedSample == null) {
            return new PreviewSnapshot(List.of(), null);
        }
        List<String> ruleTokens = materials.buildRuleTokens(selectedSample);
        if (selectedSample == cachedSample && origin.equals(cachedOrigin)
                && rotation == cachedRotation && mirror == cachedMirror
                && ruleTokens.equals(cachedRuleTokens)) {
            return new PreviewSnapshot(cachedBlocks, cachedBounds);
        }
        List<Replacement> rules;
        try {
            rules = ReplacementParser.parse(ruleTokens, selectedSample, registries);
        } catch (IllegalArgumentException e) {
            rules = List.of();
        }
        var transform = transform();
        var blocks = new ArrayList<PreviewBlock>(selectedSample.cells().size());
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (var cell : selectedSample.cells()) {
            BlockPos worldPos = origin.offset(transform.offset(cell.offset()));
            BlockState state = transform.state(Replacement.apply(rules, cell, worldPos, 0L));
            blocks.add(new PreviewBlock(worldPos, state));
            minX = Math.min(minX, worldPos.getX());
            minY = Math.min(minY, worldPos.getY());
            minZ = Math.min(minZ, worldPos.getZ());
            maxX = Math.max(maxX, worldPos.getX());
            maxY = Math.max(maxY, worldPos.getY());
            maxZ = Math.max(maxZ, worldPos.getZ());
        }
        cachedSample = selectedSample;
        cachedOrigin = origin.immutable();
        cachedRotation = rotation;
        cachedMirror = mirror;
        cachedRuleTokens = ruleTokens;
        cachedBlocks = List.copyOf(blocks);
        cachedBounds = blocks.isEmpty() ? null
                : new Bounds(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
        return new PreviewSnapshot(cachedBlocks, cachedBounds);
    }

    BatchPreview resolveBatch(BlockPos origin, HolderLookup.Provider registries,
                              Function<BlockPos, OptionalInt> surfaceY) {
        var instances = switch (placementMode) {
            case SINGLE -> throw new IllegalStateException("Not a batch preview");
            case LINE, PLANE -> RepeatPlacement.plan(selectedSample, origin, transform(), repeatSettings);
            case SCATTER -> ScatterPlacement.plan(scatterCandidates, origin, scatterSettings, surfaceY);
        };
        if (cachedBatch != null && cachedBatch.origin().equals(origin) && cachedInstances.equals(instances)) {
            return cachedBatch;
        }
        var ruleTokens = materials.buildGroupRuleTokens(instances.stream().map(PlacementInstance::sample).distinct().toList());
        if (ruleTokens.size() > 64) {
            throw new IllegalArgumentException("Batch placement supports up to 64 replacement rules");
        }
        var layout = BatchPlacement.layout(instances, BuildingSample.MAX_CELLS, sample -> placementMode == PlacementMode.SCATTER
                ? ReplacementParser.parseForScatter(ruleTokens, sample, registries)
                : ReplacementParser.parse(ruleTokens, sample, registries));
        var blocks = layout.blocks().entrySet().stream()
                .map(entry -> new PreviewBlock(entry.getKey(), entry.getValue())).toList();
        var min = new BlockPos.MutableBlockPos().set(blocks.getFirst().pos());
        var max = new BlockPos.MutableBlockPos().set(min);
        for (var block : blocks) {
            var pos = block.pos();
            min.set(Math.min(min.getX(), pos.getX()), Math.min(min.getY(), pos.getY()), Math.min(min.getZ(), pos.getZ()));
            max.set(Math.max(max.getX(), pos.getX()), Math.max(max.getY(), pos.getY()), Math.max(max.getZ(), pos.getZ()));
        }
        minLayerY = min.getY() - origin.getY();
        maxLayerY = max.getY() - origin.getY();
        layerY = Math.clamp(layerY, minLayerY, maxLayerY);
        var snapshot = new PreviewSnapshot(blocks, new Bounds(min.immutable(), max.immutable()));
        var anchors = instances.stream().map(PlacementInstance::origin).toList();
        CustomPacketPayload payload = placementMode == PlacementMode.SCATTER
                ? new ScatterPlacePayload(scatterCandidates.stream().map(BuildingSample::id).toList(), origin,
                        scatterSettings, scatterSettings.groundSnap() ? anchors.stream().map(BlockPos::getY).toList()
                                : List.of(), ruleTokens)
                : new RepeatPlacePayload(selectedSample.id(), origin, transform(), repeatSettings, ruleTokens);
        cachedInstances = instances;
        cachedBatch = new BatchPreview(origin.immutable(), snapshot, anchors, layout.overlaps(), payload);
        return cachedBatch;
    }

    BatchPreview resolveBatchForRender(BlockPos origin, Level level) {
        boolean followsGround = placementMode == PlacementMode.SCATTER && scatterSettings.groundSnap();
        long terrainTick = followsGround ? level.getGameTime() : 0;
        if (level == renderedLevel && origin.equals(renderedOrigin) && terrainTick == renderedTerrainTick) {
            return renderedPlacement == null ? null : cachedBatch;
        }
        renderedLevel = level;
        renderedOrigin = origin;
        renderedTerrainTick = terrainTick;
        renderedPlacement = null;
        batchError = null;
        try {
            var batch = resolveBatch(origin, level.registryAccess(), pos -> GroundSurface.find(level, pos));
            renderedPlacement = batch.payload();
            return batch;
        } catch (IllegalArgumentException e) {
            batchError = e.getMessage();
            return null;
        }
    }

    String batchError() {
        return batchError;
    }

    CustomPacketPayload renderedPlacement(Level level) {
        return renderedLevel == level ? renderedPlacement : null;
    }

    public void invalidateCache() {
        cachedSample = null;
        cachedOrigin = null;
        cachedBlocks = List.of();
        cachedBounds = null;
        cachedBatch = null;
        cachedInstances = List.of();
        batchError = null;
        renderedPlacement = null;
        renderedLevel = null;
        renderedOrigin = null;
        overlapCount = 0;
    }

    public static int snapCoord(int value, int snap) {
        if (snap <= 1) {
            return value;
        }
        return Math.floorDiv(value, snap) * snap;
    }

    public static String rotationLabel(Rotation rotation) {
        return switch (rotation) {
            case NONE -> "0\u00b0";
            case CLOCKWISE_90 -> "90\u00b0";
            case CLOCKWISE_180 -> "180\u00b0";
            case COUNTERCLOCKWISE_90 -> "270\u00b0";
        };
    }

    public static String mirrorLabel(Mirror mirror) {
        return switch (mirror) {
            case NONE -> "None";
            case FRONT_BACK -> "X";
            case LEFT_RIGHT -> "Z";
        };
    }

    public record PreviewBlock(BlockPos pos, BlockState state) {
        boolean overwrites(BlockState existing) {
            return !existing.isAir() && existing != state;
        }
    }

    public record Bounds(BlockPos min, BlockPos max) {}

    public record PreviewSnapshot(List<PreviewBlock> blocks, Bounds bounds) {}

    record BatchPreview(BlockPos origin, PreviewSnapshot snapshot, List<BlockPos> anchors, Set<BlockPos> overlaps,
                        CustomPacketPayload payload) {}
}
