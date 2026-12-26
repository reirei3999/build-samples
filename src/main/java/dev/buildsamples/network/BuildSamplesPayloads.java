package dev.buildsamples.network;

import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.generator.HouseGenerator;
import dev.buildsamples.placement.HouseComposer;
import dev.buildsamples.placement.HouseComposer.Draft;
import dev.buildsamples.placement.HouseComposer.Selection;
import dev.buildsamples.placement.RepeatPlacement;
import dev.buildsamples.placement.RoofDetails;
import dev.buildsamples.placement.RoofDetails.Alignment;
import dev.buildsamples.placement.RoofDetails.ChimneyStyle;
import dev.buildsamples.placement.RoofDetails.DormerPosition;
import dev.buildsamples.placement.RoofDetails.DormerStyle;
import dev.buildsamples.placement.RoofDetails.Face;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.placement.ScatterPlacement;
import dev.buildsamples.placement.TofuHousePattern;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class BuildSamplesPayloads {
    private static final int MAX_SYNC_PAYLOAD_BYTES = 8 * 1024 * 1024;
    private static boolean registered;

    private BuildSamplesPayloads() {}

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        PayloadTypeRegistry.clientboundPlay().registerLarge(
                SyncSamplesPayload.TYPE, SyncSamplesPayload.STREAM_CODEC, MAX_SYNC_PAYLOAD_BYTES);
        PayloadTypeRegistry.clientboundPlay().register(
                ActionFeedbackPayload.TYPE, ActionFeedbackPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(
                CustomSampleIdsPayload.TYPE, CustomSampleIdsPayload.STREAM_CODEC, MAX_SYNC_PAYLOAD_BYTES);
        PayloadTypeRegistry.clientboundPlay().registerLarge(
                SchematicFilesPayload.TYPE, SchematicFilesPayload.STREAM_CODEC, MAX_SYNC_PAYLOAD_BYTES);
        PayloadTypeRegistry.clientboundPlay().register(
                ApplyPalettePayload.TYPE, ApplyPalettePayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                SampleEditSelectionPayload.TYPE, SampleEditSelectionPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(
                SampleOverrideIdsPayload.TYPE, SampleOverrideIdsPayload.STREAM_CODEC, MAX_SYNC_PAYLOAD_BYTES);
        PayloadTypeRegistry.serverboundPlay().register(
                RequestSyncPayload.TYPE, RequestSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                PlaceSamplePayload.TYPE, PlaceSamplePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                CompositionPayload.TYPE, CompositionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                GeneratedHousePayload.TYPE, GeneratedHousePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                RepeatPlacePayload.TYPE, RepeatPlacePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                ScatterPlacePayload.TYPE, ScatterPlacePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                CaptureSamplePayload.TYPE, CaptureSamplePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                EditSamplePayload.TYPE, EditSamplePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                SaveSampleEditPayload.TYPE, SaveSampleEditPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                HistoryActionPayload.TYPE, HistoryActionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                RequestSchematicFilesPayload.TYPE, RequestSchematicFilesPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                ImportSamplePayload.TYPE, ImportSamplePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                RenameSamplePayload.TYPE, RenameSamplePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                DeleteSamplePayload.TYPE, DeleteSamplePayload.STREAM_CODEC);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, Rotation> ROTATION_CODEC =
            ByteBufCodecs.VAR_INT.map(
                    idx -> Rotation.values()[Math.floorMod(idx, Rotation.values().length)],
                    Rotation::ordinal).cast();

    private static final StreamCodec<RegistryFriendlyByteBuf, Mirror> MIRROR_CODEC =
            ByteBufCodecs.VAR_INT.map(
                    idx -> Mirror.values()[Math.floorMod(idx, Mirror.values().length)],
                    Mirror::ordinal).cast();

    private static final StreamCodec<RegistryFriendlyByteBuf, Category> CATEGORY_CODEC =
            ByteBufCodecs.VAR_INT.map(
                    idx -> Category.values()[Math.floorMod(idx, Category.values().length)],
                    Category::ordinal).cast();

    public record SyncSamplesPayload(List<BuildingSample> samples, int undoCount, int redoCount)
            implements CustomPacketPayload {
        public static final Type<SyncSamplesPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "sync_samples"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncSamplesPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.fromCodec(BuildingSample.CODEC).apply(ByteBufCodecs.list()),
                        SyncSamplesPayload::samples,
                        ByteBufCodecs.VAR_INT, SyncSamplesPayload::undoCount,
                        ByteBufCodecs.VAR_INT, SyncSamplesPayload::redoCount,
                        SyncSamplesPayload::new);

        public SyncSamplesPayload {
            samples = List.copyOf(samples);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ActionFeedbackPayload(boolean success, String message, int undoCount, int redoCount)
            implements CustomPacketPayload {
        public static final Type<ActionFeedbackPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "action_feedback"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActionFeedbackPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.BOOL, ActionFeedbackPayload::success,
                        ByteBufCodecs.STRING_UTF8, ActionFeedbackPayload::message,
                        ByteBufCodecs.VAR_INT, ActionFeedbackPayload::undoCount,
                        ByteBufCodecs.VAR_INT, ActionFeedbackPayload::redoCount,
                        ActionFeedbackPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RequestSyncPayload() implements CustomPacketPayload {
        public static final Type<RequestSyncPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "request_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestSyncPayload> STREAM_CODEC =
                StreamCodec.unit(new RequestSyncPayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PlaceSamplePayload(Identifier sampleId, BlockPos origin, Rotation rotation, Mirror mirror,
                                     List<String> rules) implements CustomPacketPayload {
        public static final Type<PlaceSamplePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "place_sample"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlaceSamplePayload> STREAM_CODEC =
                StreamCodec.composite(
                        Identifier.STREAM_CODEC, PlaceSamplePayload::sampleId,
                        BlockPos.STREAM_CODEC, PlaceSamplePayload::origin,
                        ROTATION_CODEC, PlaceSamplePayload::rotation,
                        MIRROR_CODEC, PlaceSamplePayload::mirror,
                        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), PlaceSamplePayload::rules,
                        PlaceSamplePayload::new);

        public PlaceSamplePayload {
            origin = origin.immutable();
            rules = List.copyOf(rules);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record CompositionPayload(PlaceSamplePayload placement, List<Selection> selections,
                                     Optional<Identifier> saveAs, Optional<TofuHousePattern.Spec> tofuSpec,
                                     RoofDetails roofDetails)
            implements CustomPacketPayload {
        public static final Type<CompositionPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "composition_v2"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Selection> SELECTION_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(48), Selection::part,
                Identifier.STREAM_CODEC, Selection::donor,
                Selection::new);
        private static final StreamCodec<RegistryFriendlyByteBuf, TofuHousePattern.Spec> TOFU_SPEC_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_INT, TofuHousePattern.Spec::width,
                        ByteBufCodecs.VAR_INT, TofuHousePattern.Spec::depth,
                        ByteBufCodecs.VAR_INT, TofuHousePattern.Spec::floorHeight,
                        ByteBufCodecs.VAR_INT, TofuHousePattern.Spec::floors,
                        TofuHousePattern.Spec::new);
        private static final StreamCodec<RegistryFriendlyByteBuf, RoofDetails> ROOF_DETAILS_CODEC = StreamCodec.of(
                (buf, details) -> {
                    buf.writeEnum(details.chimney());
                    buf.writeEnum(details.chimneyX());
                    buf.writeEnum(details.chimneyZ());
                    buf.writeEnum(details.dormer());
                    buf.writeEnum(details.dormerFace());
                    buf.writeEnum(details.dormerPosition());
                },
                buf -> new RoofDetails(buf.readEnum(ChimneyStyle.class), buf.readEnum(Alignment.class),
                        buf.readEnum(Alignment.class), buf.readEnum(DormerStyle.class), buf.readEnum(Face.class),
                        buf.readEnum(DormerPosition.class)));
        public static final StreamCodec<RegistryFriendlyByteBuf, CompositionPayload> STREAM_CODEC =
                StreamCodec.composite(
                        PlaceSamplePayload.STREAM_CODEC, CompositionPayload::placement,
                        SELECTION_CODEC.apply(ByteBufCodecs.list(HouseComposer.MAX_SELECTIONS)),
                        CompositionPayload::selections,
                        ByteBufCodecs.optional(Identifier.STREAM_CODEC), CompositionPayload::saveAs,
                        ByteBufCodecs.optional(TOFU_SPEC_CODEC), CompositionPayload::tofuSpec,
                        ROOF_DETAILS_CODEC, CompositionPayload::roofDetails,
                        CompositionPayload::new);

        public CompositionPayload {
            selections = List.copyOf(selections);
        }

        public CompositionPayload(PlaceSamplePayload placement, List<Selection> selections,
                                  Optional<Identifier> saveAs, Optional<TofuHousePattern.Spec> tofuSpec) {
            this(placement, selections, saveAs, tofuSpec, RoofDetails.NONE);
        }

        public Draft draft() {
            return new Draft(placement.sampleId(), selections, tofuSpec, roofDetails);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Place a house-generator house; the server regenerates it from the spec. */
    public record GeneratedHousePayload(HouseGenerator.Spec spec, BlockPos origin, Rotation rotation,
                                        Mirror mirror, List<String> rules) implements CustomPacketPayload {
        public static final Type<GeneratedHousePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "generated_house"));
        private static final StreamCodec<RegistryFriendlyByteBuf, HouseGenerator.Spec> SPEC_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_LONG, HouseGenerator.Spec::seed,
                        ByteBufCodecs.VAR_INT.map(
                                idx -> HouseGenerator.Roof.values()[
                                        Math.floorMod(idx, HouseGenerator.Roof.values().length)],
                                HouseGenerator.Roof::ordinal).cast(), HouseGenerator.Spec::roof,
                        ByteBufCodecs.VAR_INT, HouseGenerator.Spec::floors,
                        ByteBufCodecs.BOOL, HouseGenerator.Spec::foundation,
                        ByteBufCodecs.BOOL, HouseGenerator.Spec::porch,
                        ByteBufCodecs.BOOL, HouseGenerator.Spec::chimney,
                        ByteBufCodecs.BOOL, HouseGenerator.Spec::interior,
                        ByteBufCodecs.BOOL, HouseGenerator.Spec::stairs,
                        HouseGenerator.Spec::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, GeneratedHousePayload> STREAM_CODEC =
                StreamCodec.composite(
                        SPEC_CODEC, GeneratedHousePayload::spec,
                        BlockPos.STREAM_CODEC, GeneratedHousePayload::origin,
                        ROTATION_CODEC, GeneratedHousePayload::rotation,
                        MIRROR_CODEC, GeneratedHousePayload::mirror,
                        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), GeneratedHousePayload::rules,
                        GeneratedHousePayload::new);

        public GeneratedHousePayload {
            origin = origin.immutable();
            rules = List.copyOf(rules);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RepeatPlacePayload(Identifier sampleId, BlockPos origin, SampleTransform transform,
                                     RepeatPlacement.Settings settings, List<String> rules)
            implements CustomPacketPayload {
        public static final Type<RepeatPlacePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "repeat_place"));
        private static final StreamCodec<RegistryFriendlyByteBuf, SampleTransform> TRANSFORM_CODEC =
                StreamCodec.composite(ROTATION_CODEC, SampleTransform::rotation, MIRROR_CODEC,
                        SampleTransform::mirror, SampleTransform::new);
        private static final StreamCodec<RegistryFriendlyByteBuf, Direction> DIRECTION_CODEC =
                ByteBufCodecs.VAR_INT.map(Direction::from3DDataValue, Direction::get3DDataValue).cast();
        private static final StreamCodec<RegistryFriendlyByteBuf, RepeatPlacement.Settings> SETTINGS_CODEC =
                StreamCodec.composite(
                        DIRECTION_CODEC, RepeatPlacement.Settings::direction,
                        ByteBufCodecs.VAR_INT, RepeatPlacement.Settings::countX,
                        ByteBufCodecs.VAR_INT, RepeatPlacement.Settings::countZ,
                        ByteBufCodecs.VAR_INT, RepeatPlacement.Settings::strideX,
                        ByteBufCodecs.VAR_INT, RepeatPlacement.Settings::strideZ,
                        RepeatPlacement.Settings::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, RepeatPlacePayload> STREAM_CODEC =
                StreamCodec.composite(
                        Identifier.STREAM_CODEC, RepeatPlacePayload::sampleId,
                        BlockPos.STREAM_CODEC, RepeatPlacePayload::origin,
                        TRANSFORM_CODEC, RepeatPlacePayload::transform,
                        SETTINGS_CODEC, RepeatPlacePayload::settings,
                        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), RepeatPlacePayload::rules,
                        RepeatPlacePayload::new);

        public RepeatPlacePayload {
            origin = origin.immutable();
            rules = List.copyOf(rules);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ScatterPlacePayload(List<Identifier> sampleIds, BlockPos center, ScatterPlacement.Settings settings,
                                      List<Integer> previewHeights, List<String> rules) implements CustomPacketPayload {
        public static final Type<ScatterPlacePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "scatter_place"));
        private static final StreamCodec<RegistryFriendlyByteBuf, ScatterPlacement.Settings> SETTINGS_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_INT, ScatterPlacement.Settings::radius,
                        ByteBufCodecs.VAR_INT, ScatterPlacement.Settings::count,
                        ByteBufCodecs.VAR_INT, ScatterPlacement.Settings::minSpacing,
                        ByteBufCodecs.BOOL, ScatterPlacement.Settings::randomRotation,
                        ByteBufCodecs.BOOL, ScatterPlacement.Settings::allowMirror,
                        ByteBufCodecs.BOOL, ScatterPlacement.Settings::groundSnap,
                        ByteBufCodecs.LONG, ScatterPlacement.Settings::seed,
                        ScatterPlacement.Settings::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, ScatterPlacePayload> STREAM_CODEC =
                StreamCodec.composite(
                        Identifier.STREAM_CODEC.apply(ByteBufCodecs.list(ScatterPlacement.MAX_CANDIDATES)),
                        ScatterPlacePayload::sampleIds,
                        BlockPos.STREAM_CODEC, ScatterPlacePayload::center,
                        SETTINGS_CODEC, ScatterPlacePayload::settings,
                        ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(ScatterPlacement.MAX_INSTANCES)),
                        ScatterPlacePayload::previewHeights,
                        ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), ScatterPlacePayload::rules,
                        ScatterPlacePayload::new);

        public ScatterPlacePayload {
            sampleIds = List.copyOf(sampleIds);
            center = center.immutable();
            previewHeights = List.copyOf(previewHeights);
            rules = List.copyOf(rules);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record CaptureSamplePayload(Identifier sampleId, Category category, BlockPos from, BlockPos to)
            implements CustomPacketPayload {
        public static final Type<CaptureSamplePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "capture_sample"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CaptureSamplePayload> STREAM_CODEC =
                StreamCodec.composite(
                        Identifier.STREAM_CODEC, CaptureSamplePayload::sampleId,
                        CATEGORY_CODEC, CaptureSamplePayload::category,
                        BlockPos.STREAM_CODEC, CaptureSamplePayload::from,
                        BlockPos.STREAM_CODEC, CaptureSamplePayload::to,
                        CaptureSamplePayload::new);

        public CaptureSamplePayload {
            from = from.immutable();
            to = to.immutable();
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EditSamplePayload(Identifier sampleId) implements CustomPacketPayload {
        public static final Type<EditSamplePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "edit_sample"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EditSamplePayload> STREAM_CODEC =
                Identifier.STREAM_CODEC.map(EditSamplePayload::new, EditSamplePayload::sampleId).cast();

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SaveSampleEditPayload(Identifier sampleId, BlockPos from, BlockPos to) implements CustomPacketPayload {
        public static final Type<SaveSampleEditPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "save_sample_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveSampleEditPayload> STREAM_CODEC =
                StreamCodec.composite(
                        Identifier.STREAM_CODEC, SaveSampleEditPayload::sampleId,
                        BlockPos.STREAM_CODEC, SaveSampleEditPayload::from,
                        BlockPos.STREAM_CODEC, SaveSampleEditPayload::to,
                        SaveSampleEditPayload::new);

        public SaveSampleEditPayload {
            from = from.immutable();
            to = to.immutable();
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SampleEditSelectionPayload(Identifier dimension, Optional<CaptureSamplePayload> selection)
            implements CustomPacketPayload {
        public static final Type<SampleEditSelectionPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "sample_edit_selection"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SampleEditSelectionPayload> STREAM_CODEC =
                StreamCodec.composite(
                        Identifier.STREAM_CODEC, SampleEditSelectionPayload::dimension,
                        ByteBufCodecs.optional(CaptureSamplePayload.STREAM_CODEC), SampleEditSelectionPayload::selection,
                        SampleEditSelectionPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SampleOverrideIdsPayload(List<Identifier> ids) implements CustomPacketPayload {
        public static final Type<SampleOverrideIdsPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "sample_override_ids"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SampleOverrideIdsPayload> STREAM_CODEC =
                StreamCodec.composite(Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()),
                        SampleOverrideIdsPayload::ids, SampleOverrideIdsPayload::new);

        public SampleOverrideIdsPayload {
            ids = List.copyOf(ids);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record HistoryActionPayload(boolean redo) implements CustomPacketPayload {
        public static final Type<HistoryActionPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "history_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HistoryActionPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.BOOL, HistoryActionPayload::redo,
                        HistoryActionPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record CustomSampleIdsPayload(List<Identifier> ids) implements CustomPacketPayload {
        public static final Type<CustomSampleIdsPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "custom_sample_ids"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CustomSampleIdsPayload> STREAM_CODEC =
                StreamCodec.composite(Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()),
                        CustomSampleIdsPayload::ids, CustomSampleIdsPayload::new);

        public CustomSampleIdsPayload {
            ids = List.copyOf(ids);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RequestSchematicFilesPayload() implements CustomPacketPayload {
        public static final Type<RequestSchematicFilesPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "request_schematic_files"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestSchematicFilesPayload> STREAM_CODEC =
                StreamCodec.unit(new RequestSchematicFilesPayload());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SchematicFilesPayload(List<String> files, String error) implements CustomPacketPayload {
        public static final Type<SchematicFilesPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "schematic_files"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SchematicFilesPayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()),
                        SchematicFilesPayload::files, ByteBufCodecs.STRING_UTF8, SchematicFilesPayload::error,
                        SchematicFilesPayload::new);

        public SchematicFilesPayload {
            files = List.copyOf(files);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ImportSamplePayload(String filename, Identifier sampleId, Category category)
            implements CustomPacketPayload {
        public static final Type<ImportSamplePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "import_sample"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ImportSamplePayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.stringUtf8(1024), ImportSamplePayload::filename,
                        Identifier.STREAM_CODEC, ImportSamplePayload::sampleId,
                        CATEGORY_CODEC, ImportSamplePayload::category,
                        ImportSamplePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RenameSamplePayload(Identifier sampleId, Identifier newId) implements CustomPacketPayload {
        public static final Type<RenameSamplePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "rename_sample"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RenameSamplePayload> STREAM_CODEC =
                StreamCodec.composite(Identifier.STREAM_CODEC, RenameSamplePayload::sampleId,
                        Identifier.STREAM_CODEC, RenameSamplePayload::newId, RenameSamplePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record DeleteSamplePayload(Identifier sampleId) implements CustomPacketPayload {
        public static final Type<DeleteSamplePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "delete_sample"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DeleteSamplePayload> STREAM_CODEC =
                Identifier.STREAM_CODEC.map(DeleteSamplePayload::new, DeleteSamplePayload::sampleId).cast();

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ApplyPalettePayload(String paletteJson) implements CustomPacketPayload {
        public static final Type<ApplyPalettePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath("build_samples", "apply_palette"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ApplyPalettePayload> STREAM_CODEC =
                ByteBufCodecs.stringUtf8(32768).map(ApplyPalettePayload::new, ApplyPalettePayload::paletteJson).cast();

        public ApplyPalettePayload {
            paletteJson = paletteJson == null ? "" : paletteJson;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
