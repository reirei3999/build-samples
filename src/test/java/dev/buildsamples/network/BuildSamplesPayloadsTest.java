package dev.buildsamples.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.network.BuildSamplesPayloads.CaptureSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.CompositionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.CustomSampleIdsPayload;
import dev.buildsamples.network.BuildSamplesPayloads.DeleteSamplePayload;
import dev.buildsamples.generator.HouseGenerator;
import dev.buildsamples.network.BuildSamplesPayloads.EditSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.GeneratedHousePayload;
import dev.buildsamples.network.BuildSamplesPayloads.ImportSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.PlaceSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RenameSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RepeatPlacePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SampleEditSelectionPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SampleOverrideIdsPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SaveSampleEditPayload;
import dev.buildsamples.network.BuildSamplesPayloads.ScatterPlacePayload;
import dev.buildsamples.network.BuildSamplesPayloads.SchematicFilesPayload;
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
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

class BuildSamplesPayloadsTest {
    @Test
    void libraryPayloadsRoundTrip() {
        var id = Identifier.parse("custom:gate");
        var renamed = Identifier.parse("custom:town_gate");
        check(RequestSchematicFilesPayload.STREAM_CODEC, new RequestSchematicFilesPayload());
        check(SchematicFilesPayload.STREAM_CODEC,
                new SchematicFilesPayload(List.of("Town Gate.schem", "砦.schematic"), ""));
        check(SchematicFilesPayload.STREAM_CODEC,
                new SchematicFilesPayload(List.of(), "Requires game-master permission"));
        check(ImportSamplePayload.STREAM_CODEC, new ImportSamplePayload("Town Gate.schem", id, Category.GATE));
        check(CustomSampleIdsPayload.STREAM_CODEC, new CustomSampleIdsPayload(List.of(id, renamed)));
        check(RenameSamplePayload.STREAM_CODEC, new RenameSamplePayload(id, renamed));
        check(DeleteSamplePayload.STREAM_CODEC, new DeleteSamplePayload(id));
    }

    @Test
    void sampleEditingPayloadsRoundTrip() {
        var id = Identifier.parse("build_samples:stone_wall");
        var dimension = Identifier.parse("minecraft:overworld");
        var from = new BlockPos(-6, 63, 10);
        var to = new BlockPos(-3, 66, 11);
        check(EditSamplePayload.STREAM_CODEC, new EditSamplePayload(id));
        check(SaveSampleEditPayload.STREAM_CODEC, new SaveSampleEditPayload(id, from, to));
        check(SampleEditSelectionPayload.STREAM_CODEC, new SampleEditSelectionPayload(dimension,
                Optional.of(new CaptureSamplePayload(id, Category.WALL, from, to))));
        check(SampleEditSelectionPayload.STREAM_CODEC, new SampleEditSelectionPayload(dimension, Optional.empty()));
        check(SampleOverrideIdsPayload.STREAM_CODEC, new SampleOverrideIdsPayload(List.of(id)));
    }

    @Test
    void generatedHousePayloadRoundTrips() {
        var spec = new HouseGenerator.Spec(-123456789L, HouseGenerator.Roof.CROSS_GABLE, 3, true, false, true, true, false);
        check(GeneratedHousePayload.STREAM_CODEC, new GeneratedHousePayload(spec,
                new BlockPos(10, 64, -20), Rotation.CLOCKWISE_90, Mirror.FRONT_BACK,
                List.of("theme_forest_village")));
    }

    @Test
    void batchPayloadsRoundTripWithSettingsAndSignedHeights() {
        var id = Identifier.parse("custom:hedge");
        var origin = new BlockPos(-15, -27, 100);
        var transform = new SampleTransform(Rotation.COUNTERCLOCKWISE_90, Mirror.LEFT_RIGHT);
        check(RepeatPlacePayload.STREAM_CODEC, new RepeatPlacePayload(id, origin, transform,
                new RepeatPlacement.Settings(Direction.WEST, 11, 5, 0, 12), List.of("theme_forest_village")));
        check(ScatterPlacePayload.STREAM_CODEC, new ScatterPlacePayload(List.of(id, Identifier.parse("custom:tree")),
                origin, new ScatterPlacement.Settings(40, 3, 8, true, true, true, Long.MIN_VALUE),
                List.of(-15, -23, 11), List.of()));
        check(ScatterPlacePayload.STREAM_CODEC, new ScatterPlacePayload(List.of(), origin,
                new ScatterPlacement.Settings(1, 1, 0, false, false, false, 0), List.of(), List.of()));
    }

    @Test
    void compositionPayloadsRoundTripWithAndWithoutTofuSize() {
        var draft = new Draft(TofuHousePattern.ID, List.of(new Selection("roof", Identifier.parse("custom:roof"))),
                Optional.of(new TofuHousePattern.Spec(9, 12, 5, 2)));
        var placement = new PlaceSamplePayload(draft.base(), new BlockPos(6, 24, -15), Rotation.CLOCKWISE_90,
                Mirror.NONE, List.of("theme_forest_village"));
        var saved = check(CompositionPayload.STREAM_CODEC, new CompositionPayload(placement,
                draft.selections(), Optional.of(Identifier.parse("custom:tofu")), draft.tofuSpec()));
        assertEquals(draft, saved.draft());
        assertEquals(draft, check(CompositionPayload.STREAM_CODEC, new CompositionPayload(placement,
                draft.selections(), Optional.empty(), draft.tofuSpec())).draft());
        var existing = Identifier.parse("custom:house");
        assertEquals(new Draft(existing, List.of()), check(CompositionPayload.STREAM_CODEC, new CompositionPayload(
                new PlaceSamplePayload(existing, BlockPos.ZERO, Rotation.NONE, Mirror.NONE, List.of()),
                List.of(), Optional.empty(), Optional.empty())).draft());
    }

    @Test
    void compositionPayloadPreservesRoofDetailPlacementWhenPlacingAndSaving() {
        var details = new RoofDetails(ChimneyStyle.TWIN_FLUE, Alignment.NEGATIVE, Alignment.POSITIVE,
                DormerStyle.SHED, Face.EAST, DormerPosition.DOUBLE);
        var draft = new Draft(TofuHousePattern.ID, List.of(), Optional.of(TofuHousePattern.Spec.DEFAULT), details);
        var placement = new PlaceSamplePayload(draft.base(), new BlockPos(1, 2, 3), Rotation.CLOCKWISE_90,
                Mirror.FRONT_BACK, List.of());
        var placed = check(CompositionPayload.STREAM_CODEC, new CompositionPayload(placement,
                draft.selections(), Optional.empty(), draft.tofuSpec(), details));
        var saved = check(CompositionPayload.STREAM_CODEC, new CompositionPayload(placement,
                draft.selections(), Optional.of(Identifier.parse("custom:roof_details")), draft.tofuSpec(), details));
        assertEquals(draft, placed.draft());
        assertEquals(draft, saved.draft());
    }

    private static <T> T check(StreamCodec<RegistryFriendlyByteBuf, T> codec, T expected) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            codec.encode(buf, expected);
            T decoded = codec.decode(buf);
            assertEquals(expected, decoded);
            assertEquals(0, buf.readableBytes());
            return decoded;
        } finally {
            buf.release();
        }
    }
}
