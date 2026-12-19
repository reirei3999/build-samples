package dev.buildsamples.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.network.BuildSamplesPayloads.CustomSampleIdsPayload;
import dev.buildsamples.network.BuildSamplesPayloads.DeleteSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.ImportSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RenameSamplePayload;
import dev.buildsamples.network.BuildSamplesPayloads.RequestSchematicFilesPayload;
import dev.buildsamples.network.BuildSamplesPayloads.SchematicFilesPayload;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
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

    private static <T> void check(StreamCodec<RegistryFriendlyByteBuf, T> codec, T expected) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            codec.encode(buf, expected);
            assertEquals(expected, codec.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
