package dev.buildsamples;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.buildsamples.api.BuildingSample;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

public record ServerBuildConfig(int permissionLevel, boolean allowCreative, int maxBlockVolume,
                                List<Identifier> allowedDimensions, int overwriteWarningThreshold) {
    public static final ServerBuildConfig DEFAULT = new ServerBuildConfig(2, true, BuildingSample.MAX_CELLS, List.of(), 256);
    private static final Codec<ServerBuildConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(0, 4).optionalFieldOf("permissionLevel", DEFAULT.permissionLevel)
                    .forGetter(ServerBuildConfig::permissionLevel),
            Codec.BOOL.optionalFieldOf("allowCreative", DEFAULT.allowCreative).forGetter(ServerBuildConfig::allowCreative),
            Codec.intRange(1, BuildingSample.MAX_CELLS).optionalFieldOf("maxBlockVolume", DEFAULT.maxBlockVolume)
                    .forGetter(ServerBuildConfig::maxBlockVolume),
            Identifier.CODEC.listOf().optionalFieldOf("allowedDimensions", DEFAULT.allowedDimensions)
                    .forGetter(ServerBuildConfig::allowedDimensions),
            Codec.intRange(0, BuildingSample.MAX_CELLS)
                    .optionalFieldOf("overwriteWarningThreshold", DEFAULT.overwriteWarningThreshold)
                    .forGetter(ServerBuildConfig::overwriteWarningThreshold)
    ).apply(instance, ServerBuildConfig::new));

    public ServerBuildConfig {
        allowedDimensions = List.copyOf(allowedDimensions);
    }

    static ServerBuildConfig load(Path file) throws IOException {
        if (Files.notExists(file)) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            var json = new JsonObject();
            json.addProperty("permissionLevel", DEFAULT.permissionLevel);
            json.addProperty("allowCreative", DEFAULT.allowCreative);
            json.addProperty("maxBlockVolume", DEFAULT.maxBlockVolume);
            var dimensions = new JsonArray();
            DEFAULT.allowedDimensions.forEach(dimension -> dimensions.add(dimension.toString()));
            json.add("allowedDimensions", dimensions);
            json.addProperty("overwriteWarningThreshold", DEFAULT.overwriteWarningThreshold);
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n");
        }
        try (var reader = Files.newBufferedReader(file)) {
            var json = JsonParser.parseReader(reader);
            if (!json.isJsonObject()) {
                throw new IllegalArgumentException("Expected a JSON object");
            }
            return CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(IllegalArgumentException::new);
        } catch (RuntimeException e) {
            throw new IOException("Invalid build-samples config " + file + ": " + e.getMessage(), e);
        }
    }

    public boolean permits(CommandSourceStack source) {
        var required = switch (permissionLevel) {
            case 0 -> Commands.LEVEL_ALL;
            case 1 -> Commands.LEVEL_MODERATORS;
            case 2 -> Commands.LEVEL_GAMEMASTERS;
            case 3 -> Commands.LEVEL_ADMINS;
            case 4 -> Commands.LEVEL_OWNERS;
            default -> throw new IllegalStateException("Invalid permission level: " + permissionLevel);
        };
        var player = source.getPlayer();
        return permits(Commands.hasPermission(required).test(source), player != null && player.isCreative());
    }

    boolean permits(boolean hasRequiredLevel, boolean creative) {
        return hasRequiredLevel || (allowCreative && creative);
    }

    public void checkPermission(CommandSourceStack source) {
        if (!permits(source)) {
            throw new IllegalArgumentException("Requires OP level " + permissionLevel
                    + (allowCreative ? " or creative mode" : ""));
        }
    }

    public void checkDimension(Identifier dimension) {
        if (!allowedDimensions.isEmpty() && !allowedDimensions.contains(dimension)) {
            throw new IllegalArgumentException("Build Samples is not allowed in dimension " + dimension);
        }
    }

    public static void checkVolume(BlockPos min, BlockPos max, int limit, String subject) {
        long width = (long) max.getX() - min.getX() + 1;
        long height = (long) max.getY() - min.getY() + 1;
        long length = (long) max.getZ() - min.getZ() + 1;
        if (width > limit || height > limit || length > limit || width * height > limit
                || width * height * length > limit) {
            throw new IllegalArgumentException(subject + " exceeds " + limit + " blocks");
        }
    }
}
