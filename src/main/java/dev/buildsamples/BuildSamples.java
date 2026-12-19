package dev.buildsamples;

import dev.buildsamples.command.SampleCommands;
import dev.buildsamples.history.EditHistory;
import dev.buildsamples.network.BuildSamplesPayloads;
import dev.buildsamples.network.ServerNetworkHandler;
import dev.buildsamples.registry.SampleRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

public final class BuildSamples implements ModInitializer {
    private static final EditHistory HISTORY = new EditHistory();

    @Override
    public void onInitialize() {
        BuildSamplesPayloads.register();
        ServerNetworkHandler.register();
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) ->
                SampleCommands.register(dispatcher, registry(), history()));
    }

    public static SampleRegistry registry() {
        return Catalog.INSTANCE;
    }

    public static EditHistory history() {
        return HISTORY;
    }

    private static final class Catalog {
        private static final SampleRegistry INSTANCE = SampleRegistry.loadBuiltIns();
    }
}
