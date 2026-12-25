package dev.buildsamples.command;

import static com.mojang.brigadier.arguments.BoolArgumentType.bool;
import static com.mojang.brigadier.arguments.BoolArgumentType.getBool;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.escapeIfRequired;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.string;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.arguments.IdentifierArgument.getId;
import static net.minecraft.commands.arguments.IdentifierArgument.id;
import static net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos;
import static net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.buildsamples.BuildSamples;
import dev.buildsamples.api.BuildEditEvents.Edit;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.generator.HouseSampleFactory;
import dev.buildsamples.importer.SchematicImporter;
import dev.buildsamples.network.ServerNetworkHandler;
import dev.buildsamples.placement.BuildEdits;
import dev.buildsamples.placement.RepeatPlacement;
import dev.buildsamples.placement.SampleCapture;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.placement.ScatterPlacement;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPalette;
import dev.buildsamples.swap.MaterialPaletteStore;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import dev.buildsamples.swap.VariationSeedMode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class SampleCommands {
    private static final int PAGE_SIZE = 24;
    private static final Map<String, Rotation> ROTATIONS = Map.of(
            "0", Rotation.NONE, "90", Rotation.CLOCKWISE_90, "180", Rotation.CLOCKWISE_180,
            "270", Rotation.COUNTERCLOCKWISE_90);
    private static final Map<String, Mirror> MIRRORS = Map.of(
            "none", Mirror.NONE, "x", Mirror.FRONT_BACK, "z", Mirror.LEFT_RIGHT);
    private static final Map<String, Direction> DIRECTIONS = Map.of(
            "north", Direction.NORTH, "east", Direction.EAST, "south", Direction.SOUTH, "west", Direction.WEST);

    private SampleCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, SampleRegistry registry) {
        dispatcher.register(literal("buildsamples")
                .then(literal("list")
                        .executes(ctx -> list(ctx.getSource(), registry, null, 1))
                        .then(literal("page").then(argument("page", integer(1)).executes(ctx ->
                                list(ctx.getSource(), registry, null, getInteger(ctx, "page")))))
                        .then(category().executes(ctx -> run(ctx, () -> list(ctx.getSource(), registry, category(ctx), 1)))
                                .then(literal("page").then(argument("page", integer(1)).executes(ctx -> run(ctx, () ->
                                        list(ctx.getSource(), registry, category(ctx), getInteger(ctx, "page"))))))))
                .then(literal("presets")
                        .executes(ctx -> presets(ctx.getSource(), "", 1))
                        .then(literal("page").then(argument("page", integer(1)).executes(ctx ->
                                presets(ctx.getSource(), "", getInteger(ctx, "page")))))
                        .then(argument("prefix", word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        builder.getRemaining().isEmpty() ? List.of("theme_") : MaterialPresets.names(), builder))
                                .executes(ctx -> presets(ctx.getSource(), getString(ctx, "prefix"), 1))
                                .then(literal("page").then(argument("page", integer(1)).executes(ctx ->
                                        presets(ctx.getSource(), getString(ctx, "prefix"), getInteger(ctx, "page")))))))
                .then(literal("capture")
                        .then(argument("sample", id())
                                .then(category().then(argument("from", blockPos()).then(argument("to", blockPos())
                                        .executes(ctx -> run(ctx, () -> capture(ctx, registry))))))))
                .then(literal("import")
                        .executes(ctx -> run(ctx, () -> listSchematics(ctx.getSource())))
                        .then(argument("file", string())
                                .suggests((ctx, builder) -> BuildSamples.config().permits(ctx.getSource())
                                        ? suggestSchematics(builder).buildFuture() : builder.buildFuture())
                                .executes(ctx -> run(ctx, () -> importSample(ctx, registry, Category.OTHER, false)))
                                .then(category()
                                        .executes(ctx -> run(ctx, () -> importSample(ctx, registry, category(ctx), false)))
                                        .then(argument("sample", id()).executes(ctx ->
                                                run(ctx, () -> importSample(ctx, registry, category(ctx), true)))))))
                .then(literal("place")
                        .then(placeArguments(registry)))
                .then(literal("house")
                        .then(argument("origin", blockPos())
                                .executes(ctx -> run(ctx, () -> house(ctx, ThreadLocalRandom.current().nextLong())))
                                .then(argument("seed", longArg())
                                        .executes(ctx -> run(ctx, () -> house(ctx, getLong(ctx, "seed")))))))
                .then(repeatCommand(registry, false))
                .then(repeatCommand(registry, true))
                .then(scatterCommand(registry))
                .then(literal("swap")
                        .then(argument("from", blockPos()).then(argument("to", blockPos()).then(rules(null)
                                .executes(ctx -> run(ctx, () -> swap(ctx)))))))
                .then(literal("confirm").executes(ctx -> run(ctx, () -> confirm(ctx.getSource()))))
                .then(literal("undo")
                        .executes(ctx -> run(ctx, () -> historyAction(ctx.getSource(), false))))
                .then(literal("redo")
                        .executes(ctx -> run(ctx, () -> historyAction(ctx.getSource(), true))))
                .then(literal("palette")
                        .executes(ctx -> run(ctx, () -> listPalettes(ctx.getSource())))
                        .then(literal("list")
                                .executes(ctx -> run(ctx, () -> listPalettes(ctx.getSource()))))
                        .then(literal("show")
                                .then(paletteName("name")
                                        .executes(ctx -> run(ctx, () -> showPalette(ctx.getSource(), getString(ctx, "name"))))))
                        .then(literal("save")
                                .then(argument("name", word())
                                        .then(argument("spec", greedyString())
                                                .suggests(SampleCommands::suggestPaletteSpec)
                                                .executes(ctx -> run(ctx, () -> savePalette(
                                                        ctx.getSource(), getString(ctx, "name"), getString(ctx, "spec")))))))
                        .then(literal("rename")
                                .then(paletteName("old_name")
                                        .then(argument("new_name", word())
                                                .executes(ctx -> run(ctx, () -> renamePalette(
                                                        ctx.getSource(), getString(ctx, "old_name"), getString(ctx, "new_name")))))))
                        .then(literal("delete")
                                .then(paletteName("name")
                                        .executes(ctx -> run(ctx, () -> deletePalette(ctx.getSource(), getString(ctx, "name"))))))
                        .then(literal("apply")
                                .then(paletteName("name")
                                        .executes(ctx -> run(ctx, () -> applyPalette(ctx.getSource(), getString(ctx, "name"))))))
                        .then(literal("clear")
                                .executes(ctx -> run(ctx, () -> clearPalette(ctx.getSource()))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Identifier> placeArguments(SampleRegistry registry) {
        var origin = placement(argument("origin", blockPos()), registry, false, false);
        var rotation = placement(argument("rotation", word()), registry, true, false)
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(ROTATIONS.keySet(), builder));
        var mirror = placement(argument("mirror", word()), registry, true, true)
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MIRRORS.keySet(), builder));
        return argument("sample", id())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        registry.list(ctx.getSource().getServer()).stream().map(sample -> sample.id().toString()), builder))
                .then(origin.then(rotation.then(mirror)));
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> placement(
            RequiredArgumentBuilder<CommandSourceStack, T> node, SampleRegistry registry,
            boolean hasRotation, boolean hasMirror) {
        return node.executes(ctx -> run(ctx, () -> place(ctx, registry, hasRotation, hasMirror, false)))
                .then(literal("with").then(rules(registry).executes(ctx ->
                        run(ctx, () -> place(ctx, registry, hasRotation, hasMirror, true)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> repeatCommand(SampleRegistry registry, boolean plane) {
        var count = argument(plane ? "columns" : "count", integer(1, RepeatPlacement.MAX_INSTANCES));
        if (plane) {
            var rows = argument("rows", integer(1, RepeatPlacement.MAX_INSTANCES));
            var strideZ = repeatOptions(argument("rowStride", integer(0, RepeatPlacement.MAX_STRIDE)),
                    registry, true, true, true);
            var strideX = repeatOptions(argument("stride", integer(0, RepeatPlacement.MAX_STRIDE)),
                    registry, true, true, false).then(strideZ);
            count.then(repeatOptions(rows, registry, true, false, false).then(strideX));
        } else {
            repeatOptions(count, registry, false, false, false)
                    .then(repeatOptions(argument("stride", integer(0, RepeatPlacement.MAX_STRIDE)),
                            registry, false, true, false));
        }
        return literal(plane ? "plane" : "line").then(argument("sample", id())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        registry.list(ctx.getSource().getServer()).stream().map(sample -> sample.id().toString()), builder))
                .then(argument("origin", blockPos()).then(argument("direction", word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(DIRECTIONS.keySet(), builder))
                        .then(count))));
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> repeatOptions(
            RequiredArgumentBuilder<CommandSourceStack, T> node, SampleRegistry registry,
            boolean plane, boolean stride, boolean rowStride) {
        return node.executes(ctx -> run(ctx, () -> repeat(ctx, registry, plane, stride, rowStride, false)))
                .then(literal("with").then(rules(registry).executes(ctx ->
                        run(ctx, () -> repeat(ctx, registry, plane, stride, rowStride, true)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> scatterCommand(SampleRegistry registry) {
        return literal("scatter")
                .then(argument("group", id()).suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        Stream.concat(Stream.concat(Stream.of("all", "tag:"), Arrays.stream(Category.values())
                                        .map(value -> "category:" + value.getSerializedName())),
                                registry.list(ctx.getSource().getServer()).stream().map(sample -> sample.id().toString())),
                        builder)).then(scatterArguments(registry, false)))
                .then(literal("samples").then(argument("ids", string()).then(scatterArguments(registry, true))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> scatterArguments(SampleRegistry registry,
                                                                                   boolean explicitIds) {
        var snap = scatterOptions(argument("groundSnap", bool()), registry, explicitIds, false)
                .then(literal("seed").then(scatterOptions(argument("seed", longArg()), registry, explicitIds, true)));
        return argument("origin", blockPos())
                .then(argument("radius", integer(1, ScatterPlacement.MAX_RADIUS))
                .then(argument("count", integer(1, ScatterPlacement.MAX_INSTANCES))
                .then(argument("spacing", integer(0, ScatterPlacement.MAX_RADIUS * 2))
                .then(argument("randomRotation", bool())
                .then(argument("mirror", bool()).then(snap))))));
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> scatterOptions(
            RequiredArgumentBuilder<CommandSourceStack, T> node, SampleRegistry registry,
            boolean explicitIds, boolean seed) {
        return node.executes(ctx -> run(ctx, () -> scatter(ctx, registry, explicitIds, seed, false)))
                .then(literal("with").then(argument("rules", greedyString())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MaterialPresets.names(), builder))
                        .executes(ctx -> run(ctx, () -> scatter(ctx, registry, explicitIds, seed, true)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> category() {
        return argument("category", word()).suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                Arrays.stream(Category.values()).map(Category::getSerializedName), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> paletteName(String argName) {
        return argument(argName, word()).suggests((ctx, builder) -> {
            if (!BuildSamples.config().permits(ctx.getSource())) {
                return builder.buildFuture();
            }
            try {
                var names = MaterialPaletteStore.defaultStore().list().stream().map(MaterialPalette::id);
                return SharedSuggestionProvider.suggest(names, builder);
            } catch (IOException ignored) {
                return builder.buildFuture();
            }
        });
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestPaletteSpec(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        int start = builder.getStart() + remaining.lastIndexOf(' ') + 1;
        var offset = builder.createOffset(start);
        return SharedSuggestionProvider.suggest(List.of(
                "wall=", "roof=", "frame=", "trim=", "floor=", "glass=", "foliage=",
                "wood=", "stone=", "theme=", "weathering=", "seed="), offset);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> rules(SampleRegistry registry) {
        return argument("rules", greedyString()).suggests((ctx, builder) -> {
            String remaining = builder.getRemaining();
            int start = builder.getStart() + remaining.lastIndexOf(' ') + 1;
            var offset = builder.createOffset(start);
            String token = offset.getRemaining();
            if (registry == null) {
                var swapSuggestions = Stream.concat(
                        MaterialPresets.swapNames().stream(),
                        Stream.concat(MaterialPresets.weatheringNames().stream(), Stream.of("seed=random", "seed=world")));
                return token.isEmpty() ? offset.buildFuture()
                        : SharedSuggestionProvider.suggest(swapSuggestions, offset);
            }
            var roles = registry.find(ctx.getSource().getServer(), getId(ctx, "sample")).stream()
                    .flatMap(sample -> sample.cells().stream()).map(BuildingSample.Cell::role)
                    .filter(role -> !role.isEmpty()).distinct().sorted().toList();
            int equals = token.indexOf('=');
            if (token.startsWith("@") && equals >= 0 && roles.contains(token.substring(1, equals))) {
                if (token.length() == equals + 1) {
                    return offset.createOffset(start + equals + 1).suggest("%").buildFuture();
                }
                if (token.charAt(equals + 1) == '%') {
                    var preset = offset.createOffset(start + equals + 2);
                    return SharedSuggestionProvider.suggest(preset.getRemaining().isEmpty()
                            ? MaterialPresets.themeNames() : MaterialPresets.names(), preset);
                }
            }
            var paletteSuggestions = new ArrayList<String>();
            if (BuildSamples.config().permits(ctx.getSource())) {
                try {
                    for (var palette : MaterialPaletteStore.defaultStore().list()) {
                        paletteSuggestions.add("palette:" + palette.id());
                    }
                } catch (IOException ignored) {
                    // Ignore palette listing errors during tab completion.
                }
            }
            var baseNames = token.isEmpty()
                    ? Stream.concat(MaterialPresets.themeNames().stream(), MaterialPresets.weatheringNames().stream())
                    : MaterialPresets.names().stream();
            var combined = Stream.concat(
                    Stream.concat(baseNames, Stream.concat(paletteSuggestions.stream(), Stream.of("seed=random", "seed=world"))),
                    roles.stream().map(role -> "@" + role + "="));
            return SharedSuggestionProvider.suggest(combined, offset);
        });
    }

    private static int list(CommandSourceStack source, SampleRegistry registry, Category category, int page) {
        var samples = registry.list(source.getServer()).stream()
                .filter(sample -> category == null || sample.category() == category).toList();
        return show(source, "Samples", samples.stream()
                .map(sample -> sample.id() + " (" + sample.category().getSerializedName() + ")").toList(), page);
    }

    private static int presets(CommandSourceStack source, String prefix, int page) {
        var names = MaterialPresets.names().stream().filter(name -> name.startsWith(prefix)).toList();
        return show(source, "Material presets", names, page);
    }

    private static int show(CommandSourceStack source, String label, List<String> entries, int page) {
        int pages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page > pages) {
            source.sendFailure(Component.literal(label + ": page " + page + " does not exist (1–" + pages + ")"));
            return 0;
        }
        int start = (page - 1) * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, entries.size());
        String content = entries.isEmpty() ? "none" : String.join(", ", entries.subList(start, end));
        source.sendSuccess(() -> Component.literal(label + " (" + page + "/" + pages + "): " + content), false);
        return entries.size();
    }

    private static int capture(CommandContext<CommandSourceStack> ctx, SampleRegistry registry) {
        var source = ctx.getSource();
        BuildSamples.config().checkPermission(source);
        var sample = SampleCapture.capture(source.getLevel(), getId(ctx, "sample"), category(ctx),
                getBlockPos(ctx, "from"), getBlockPos(ctx, "to"));
        registry.register(source.getServer(), sample);
        ServerNetworkHandler.broadcastSamples(source.getServer());
        source.sendSuccess(() -> Component.literal("Captured " + sample.id() + " (" + sample.cells().size() + " blocks)"), false);
        return sample.cells().size();
    }

    private static int listSchematics(CommandSourceStack source) throws IOException {
        BuildSamples.config().checkPermission(source);
        var dir = SchematicImporter.defaultDirectory();
        var files = SchematicImporter.listFiles(dir);
        var names = files.isEmpty() ? "none" : String.join(", ", files);
        source.sendSuccess(() -> Component.literal("Schematics in " + dir + ": " + names), false);
        return files.size();
    }

    private static SuggestionsBuilder suggestSchematics(SuggestionsBuilder builder) {
        try {
            String prefix = builder.getRemainingLowerCase();
            for (String file : SchematicImporter.listFiles(SchematicImporter.defaultDirectory())) {
                String escaped = escapeIfRequired(file);
                if (file.toLowerCase(Locale.ROOT).startsWith(prefix) || escaped.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    builder.suggest(escaped);
                }
            }
        } catch (IOException ignored) {
            // Listing failures are reported when the command is run.
        }
        return builder;
    }

    private static int importSample(CommandContext<CommandSourceStack> ctx, SampleRegistry registry,
                                    Category category, boolean explicitId) throws IOException {
        var source = ctx.getSource();
        var config = BuildSamples.config();
        config.checkPermission(source);
        config.checkDimension(source.getLevel().dimension().identifier());
        String filename = getString(ctx, "file");
        var file = SchematicImporter.resolveFile(SchematicImporter.defaultDirectory(), filename);
        var id = explicitId ? getId(ctx, "sample") : SchematicImporter.defaultSampleId(filename);
        var sample = SchematicImporter.importFile(file, id, category, config.maxBlockVolume());
        registry.register(source.getServer(), sample);
        ServerNetworkHandler.broadcastSamples(source.getServer());
        source.sendSuccess(() -> Component.literal("Imported " + id + " (" + category.getSerializedName()
                + ", " + sample.cells().size() + " blocks)"), false);
        return sample.cells().size();
    }

    private static int place(CommandContext<CommandSourceStack> ctx, SampleRegistry registry,
                             boolean hasRotation, boolean hasMirror, boolean useRules) {
        var source = ctx.getSource();
        BuildSamples.config().checkPermission(source);
        Identifier id = getId(ctx, "sample");
        BuildingSample sample = registry.find(source.getServer(), id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + id));
        var ruleTokens = new ArrayList<String>();
        if (useRules) {
            String raw = getString(ctx, "rules").strip();
            if (!raw.isEmpty()) {
                ruleTokens.addAll(List.of(raw.split("\\s+")));
            }
        }
        Optional<UUID> playerId = actor(source);
        boolean hasExplicitPalette = ruleTokens.stream().anyMatch(t -> t.startsWith("palette:"));
        boolean hasExplicitSeed = ruleTokens.stream().anyMatch(t -> t.toLowerCase(Locale.ROOT).startsWith("seed="));
        if (!hasExplicitPalette && playerId.isPresent()) {
            var activeId = ServerNetworkHandler.activePalette(playerId.get());
            if (activeId.isPresent()) {
                try {
                    var activePalette = MaterialPaletteStore.defaultStore().find(activeId.get());
                    if (activePalette.isPresent()) {
                        var palette = activePalette.get();
                        Long seedOverride = (!hasExplicitSeed
                                && palette.weathering().isEnabled()
                                && palette.seedMode() == VariationSeedMode.PER_PLACEMENT)
                                ? ServerNetworkHandler.nextPlacementSeed(playerId.get()) : null;
                        for (String paletteToken : palette.toRuleTokens(sample, seedOverride)) {
                            if (hasExplicitSeed && paletteToken.toLowerCase(Locale.ROOT).startsWith("seed=")) {
                                continue;
                            }
                            ruleTokens.add(paletteToken);
                        }
                    }
                } catch (IOException e) {
                    throw new IllegalArgumentException("Could not load active palette '" + activeId.get() + "'");
                }
            }
        }
        var rules = ruleTokens.isEmpty()
                ? List.<Replacement>of()
                : ReplacementParser.parse(ruleTokens, sample, source.registryAccess());
        var plan = BuildEdits.planPlacement(source.getLevel(), sample, getBlockPos(ctx, "origin"),
                new SampleTransform(hasRotation ? rotation(ctx) : Rotation.NONE, hasMirror ? mirror(ctx) : Mirror.NONE),
                rules);
        String label = "Place " + id;
        var edit = BuildSamples.confirmations().apply(source.getLevel(), playerId, plan, label);
        recordHistory(source, edit, label);
        return reportChanges(source, "Placed " + id, edit.changes().size());
    }

    private static int house(CommandContext<CommandSourceStack> ctx, long seed) {
        var source = ctx.getSource();
        BuildSamples.config().checkPermission(source);
        var sample = HouseSampleFactory.create(seed);
        var plan = BuildEdits.planPlacement(source.getLevel(), sample, getBlockPos(ctx, "origin"),
                SampleTransform.IDENTITY, List.of());
        String label = "Place generated house (seed " + seed + ")";
        var edit = BuildSamples.confirmations().apply(source.getLevel(), actor(source), plan, label);
        recordHistory(source, edit, label);
        return reportChanges(source, "Placed generated house (seed " + seed + ")", edit.changes().size());
    }

    private static int listPalettes(CommandSourceStack source) throws IOException {
        BuildSamples.config().checkPermission(source);
        var palettes = MaterialPaletteStore.defaultStore().list();
        Optional<String> active = actor(source).flatMap(ServerNetworkHandler::activePalette);
        if (palettes.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No saved material palettes in "
                    + MaterialPaletteStore.defaultDirectory()), false);
            return 0;
        }
        var entries = palettes.stream().map(p -> {
            String marker = active.map(a -> a.equals(p.id()) ? " [active]" : "").orElse("");
            return p.id() + marker + " (" + p.summary() + ")";
        }).toList();
        source.sendSuccess(() -> Component.literal("Material palettes (" + palettes.size() + "): "
                + String.join("; ", entries)), false);
        return palettes.size();
    }

    private static int showPalette(CommandSourceStack source, String name) throws IOException {
        BuildSamples.config().checkPermission(source);
        var palette = MaterialPaletteStore.defaultStore().find(name)
                .orElseThrow(() -> new IllegalArgumentException("Unknown palette: " + name));
        source.sendSuccess(() -> Component.literal("Palette " + palette.id()
                + " [" + palette.displayName() + "]: " + palette.summary()
                + " (seedMode=" + palette.seedMode().serializedName() + ")"), false);
        return 1;
    }

    private static int savePalette(CommandSourceStack source, String name, String spec) throws IOException {
        BuildSamples.config().checkPermission(source);
        var palette = MaterialPalette.parseSpec(name, spec);
        MaterialPaletteStore.defaultStore().save(palette);
        source.sendSuccess(() -> Component.literal("Saved palette '" + palette.id() + "': " + palette.summary()), false);
        return 1;
    }

    private static int renamePalette(CommandSourceStack source, String oldName, String newName) throws IOException {
        BuildSamples.config().checkPermission(source);
        var renamed = MaterialPaletteStore.defaultStore().rename(oldName, newName, newName);
        ServerPlayer player = source.getPlayer();
        if (player != null && ServerNetworkHandler.activePalette(player.getUUID()).map(oldName::equals).orElse(false)) {
            ServerNetworkHandler.setActivePalette(player, renamed);
        }
        source.sendSuccess(() -> Component.literal("Renamed palette '" + oldName + "' to '" + renamed.id() + "'"), false);
        return 1;
    }

    private static int deletePalette(CommandSourceStack source, String name) throws IOException {
        BuildSamples.config().checkPermission(source);
        MaterialPaletteStore.defaultStore().delete(name);
        ServerPlayer player = source.getPlayer();
        if (player != null && ServerNetworkHandler.activePalette(player.getUUID()).map(name::equals).orElse(false)) {
            ServerNetworkHandler.setActivePalette(player, null);
        }
        source.sendSuccess(() -> Component.literal("Deleted palette '" + name + "'"), false);
        return 1;
    }

    private static int applyPalette(CommandSourceStack source, String name) throws IOException {
        BuildSamples.config().checkPermission(source);
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            throw new IllegalArgumentException("Applying an active palette must be run by a player");
        }
        var palette = MaterialPaletteStore.defaultStore().find(name)
                .orElseThrow(() -> new IllegalArgumentException("Unknown palette: " + name));
        ServerNetworkHandler.setActivePalette(player, palette);
        source.sendSuccess(() -> Component.literal("Applied palette '" + palette.id() + "': " + palette.summary()), false);
        return 1;
    }

    private static int clearPalette(CommandSourceStack source) {
        BuildSamples.config().checkPermission(source);
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            throw new IllegalArgumentException("Clearing an active palette must be run by a player");
        }
        ServerNetworkHandler.setActivePalette(player, null);
        source.sendSuccess(() -> Component.literal("Cleared active material palette"), false);
        return 1;
    }

    private static int swap(CommandContext<CommandSourceStack> ctx) {
        var source = ctx.getSource();
        BuildSamples.config().checkPermission(source);
        var rules = ReplacementParser.parse(getString(ctx, "rules"), null, source.registryAccess());
        var plan = BuildEdits.planRegionSwap(source.getLevel(), getBlockPos(ctx, "from"), getBlockPos(ctx, "to"), rules);
        String label = "Swap region";
        var edit = BuildSamples.confirmations().apply(source.getLevel(), actor(source), plan, label);
        recordHistory(source, edit, label);
        return reportChanges(source, "Swapped region materials", edit.changes().size());
    }

    private static int repeat(CommandContext<CommandSourceStack> ctx, SampleRegistry registry,
                              boolean plane, boolean stride, boolean rowStride, boolean useRules) {
        var source = ctx.getSource();
        BuildSamples.config().checkPermission(source);
        var sample = findSample(source, registry, getId(ctx, "sample"));
        var settings = new RepeatPlacement.Settings(option(DIRECTIONS, getString(ctx, "direction"), "direction"),
                getInteger(ctx, plane ? "columns" : "count"), plane ? getInteger(ctx, "rows") : 1,
                stride ? getInteger(ctx, "stride") : 0, rowStride ? getInteger(ctx, "rowStride") : 0);
        var rules = useRules
                ? ReplacementParser.parse(getString(ctx, "rules"), sample, source.registryAccess())
                : List.<Replacement>of();
        var plan = BuildEdits.planRepeat(source.getLevel(), sample, getBlockPos(ctx, "origin"),
                SampleTransform.IDENTITY, settings, rules);
        return applyBatch(source, plan, (plane ? "Plane " : "Line ") + sample.id());
    }

    private static int scatter(CommandContext<CommandSourceStack> ctx, SampleRegistry registry,
                               boolean explicitIds, boolean useSeed, boolean useRules) {
        var source = ctx.getSource();
        BuildSamples.config().checkPermission(source);
        var candidates = explicitIds
                ? Arrays.stream(getString(ctx, "ids").split(",", -1)).map(String::strip).distinct()
                        .limit(ScatterPlacement.MAX_CANDIDATES + 1L).map(id -> {
                            var parsed = Identifier.tryParse(id);
                            if (parsed == null || parsed.getPath().isEmpty()) {
                                throw new IllegalArgumentException("Invalid sample ID: " + id);
                            }
                            return findSample(source, registry, parsed);
                        }).toList()
                : scatterGroup(source, registry, getId(ctx, "group"));
        var settings = new ScatterPlacement.Settings(getInteger(ctx, "radius"), getInteger(ctx, "count"),
                getInteger(ctx, "spacing"), getBool(ctx, "randomRotation"), getBool(ctx, "mirror"),
                getBool(ctx, "groundSnap"), useSeed ? getLong(ctx, "seed") : ThreadLocalRandom.current().nextLong());
        var rules = useRules ? List.of(getString(ctx, "rules").strip().split("\\s+")) : List.<String>of();
        var plan = BuildEdits.planScatter(source.getLevel(), candidates, getBlockPos(ctx, "origin"), settings,
                rules, List.of());
        return applyBatch(source, plan, "Scatter " + settings.count() + " samples");
    }

    private static List<BuildingSample> scatterGroup(CommandSourceStack source, SampleRegistry registry,
                                                      Identifier group) {
        return switch (group.getNamespace()) {
            case "category" -> {
                var category = category(group.getPath());
                yield registry.list(source.getServer()).stream().filter(sample -> sample.category() == category).toList();
            }
            case "tag" -> registry.list(source.getServer()).stream()
                    .filter(sample -> ScatterPlacement.matchesKeyword(sample, group.getPath())).toList();
            case "minecraft" -> group.getPath().equals("all") ? registry.list(source.getServer())
                    : List.of(findSample(source, registry, group));
            default -> List.of(findSample(source, registry, group));
        };
    }

    private static BuildingSample findSample(CommandSourceStack source, SampleRegistry registry, Identifier id) {
        return registry.find(source.getServer(), id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + id));
    }

    private static int applyBatch(CommandSourceStack source, BuildEdits.Plan plan, String label) {
        var edit = BuildSamples.confirmations().apply(source.getLevel(), actor(source), plan, label);
        recordHistory(source, edit, label);
        return reportChanges(source, label, edit.changes().size());
    }

    private static int confirm(CommandSourceStack source) {
        BuildSamples.config().checkPermission(source);
        var player = actor(source).orElseThrow(() -> new IllegalArgumentException("Confirmation must be run by a player"));
        var confirmed = BuildSamples.confirmations().confirm(source.getLevel(), player);
        recordHistory(source, confirmed.edit(), confirmed.label());
        return reportChanges(source, "Confirmed " + confirmed.label(), confirmed.edit().changes().size());
    }

    private static int historyAction(CommandSourceStack source, boolean redo) {
        BuildSamples.config().checkPermission(source);
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            throw new IllegalArgumentException("Undo/redo must be run by a player");
        }
        var history = BuildSamples.history(source.getServer());
        var result = redo
                ? history.redo(source.getServer(), player.getUUID())
                : history.undo(source.getServer(), player.getUUID());
        ServerNetworkHandler.syncPlayer(player);
        String verb = redo ? "Redid " : "Undid ";
        return reportChanges(source, verb + result.label(), result.changedBlocks());
    }

    private static void recordHistory(CommandSourceStack source, Edit edit, String label) {
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            BuildSamples.history(source.getServer()).record(player.getUUID(), source.getLevel().dimension(), edit, label);
            ServerNetworkHandler.syncPlayer(player);
        }
    }

    private static Category category(CommandContext<CommandSourceStack> ctx) {
        return category(getString(ctx, "category"));
    }

    private static Category category(String name) {
        return Arrays.stream(Category.values()).filter(value -> value.getSerializedName().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown category: " + name));
    }

    private static Rotation rotation(CommandContext<CommandSourceStack> ctx) {
        return option(ROTATIONS, getString(ctx, "rotation"), "rotation");
    }

    private static Mirror mirror(CommandContext<CommandSourceStack> ctx) {
        return option(MIRRORS, getString(ctx, "mirror"), "mirror");
    }

    private static <T> T option(Map<String, T> values, String key, String label) {
        T value = values.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Unknown " + label + ": " + key);
        }
        return value;
    }

    private static Optional<UUID> actor(CommandSourceStack source) {
        return Optional.ofNullable(source.getPlayer()).map(Entity::getUUID);
    }

    private static int reportChanges(CommandSourceStack source, String description, int count) {
        source.sendSuccess(() -> Component.literal(description + ": " + count + " blocks changed"), false);
        return count;
    }

    private static int run(CommandContext<CommandSourceStack> ctx, CommandAction action) {
        try {
            return action.execute();
        } catch (IllegalArgumentException | IOException e) {
            ctx.getSource().sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
    }

    @FunctionalInterface
    private interface CommandAction {
        int execute() throws IOException;
    }
}
