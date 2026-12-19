package dev.buildsamples;

import dev.buildsamples.command.SampleCommands;
import dev.buildsamples.history.EditHistory;
import dev.buildsamples.network.BuildSamplesPayloads;
import dev.buildsamples.network.ServerNetworkHandler;
import dev.buildsamples.placement.OverwriteConfirmation;
import dev.buildsamples.registry.SampleRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

public final class BuildSamples implements ModInitializer {
    private static final OverwriteConfirmation CONFIRMATIONS = new OverwriteConfirmation();
    private static ServerBuildConfig config = ServerBuildConfig.DEFAULT;

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            try {
                config = ServerBuildConfig.load(FabricLoader.getInstance().getConfigDir().resolve("build-samples.json"));
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot load build-samples.json", e);
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(BuildSamples::history);
        BuildSamplesPayloads.register();
        ServerNetworkHandler.register();
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) ->
                SampleCommands.register(dispatcher, registry()));
    }

    public static SampleRegistry registry() {
        return Catalog.INSTANCE;
    }

    public static ServerBuildConfig config() {
        return config;
    }

    public static OverwriteConfirmation confirmations() {
        return CONFIRMATIONS;
    }

    public static EditHistory history(MinecraftServer server) {
        return EditHistory.get(server);
    }

    private static final class Catalog {
        private static final SampleRegistry INSTANCE = SampleRegistry.loadBuiltIns();
    }
}
