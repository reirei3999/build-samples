package dev.buildsamples;

import dev.buildsamples.command.SampleCommands;
import dev.buildsamples.registry.SampleRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

public final class BuildSamples implements ModInitializer {
    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) ->
                SampleCommands.register(dispatcher, registry()));
    }

    public static SampleRegistry registry() {
        return Catalog.INSTANCE;
    }

    private static final class Catalog {
        private static final SampleRegistry INSTANCE = SampleRegistry.loadBuiltIns();
    }
}
