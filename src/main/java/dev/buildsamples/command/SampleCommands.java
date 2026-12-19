package dev.buildsamples.command;

import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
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
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.importer.SchematicImporter;
import dev.buildsamples.placement.BuildEdits;
import dev.buildsamples.placement.SampleCapture;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class SampleCommands {
    private static final int PAGE_SIZE = 24;
    private static final Map<String, Rotation> ROTATIONS = Map.of(
            "0", Rotation.NONE, "90", Rotation.CLOCKWISE_90, "180", Rotation.CLOCKWISE_180,
            "270", Rotation.COUNTERCLOCKWISE_90);
    private static final Map<String, Mirror> MIRRORS = Map.of(
            "none", Mirror.NONE, "x", Mirror.FRONT_BACK, "z", Mirror.LEFT_RIGHT);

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
                .then(literal("capture").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(argument("sample", id())
                                .then(category().then(argument("from", blockPos()).then(argument("to", blockPos())
                                        .executes(ctx -> run(ctx, () -> capture(ctx, registry))))))))
                .then(literal("import").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(ctx -> run(ctx, () -> listSchematics(ctx.getSource())))
                        .then(argument("file", string())
                                .suggests((ctx, builder) -> suggestSchematics(builder).buildFuture())
                                .executes(ctx -> run(ctx, () -> importSample(ctx, registry, Category.OTHER, false)))
                                .then(category()
                                        .executes(ctx -> run(ctx, () -> importSample(ctx, registry, category(ctx), false)))
                                        .then(argument("sample", id()).executes(ctx ->
                                                run(ctx, () -> importSample(ctx, registry, category(ctx), true)))))))
                .then(literal("place").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(placeArguments(registry)))
                .then(literal("swap").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(argument("from", blockPos()).then(argument("to", blockPos()).then(rules(null)
                                .executes(ctx -> run(ctx, () -> swap(ctx))))))));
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

    private static RequiredArgumentBuilder<CommandSourceStack, String> category() {
        return argument("category", word()).suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                Arrays.stream(Category.values()).map(Category::getSerializedName), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> rules(SampleRegistry registry) {
        return argument("rules", greedyString()).suggests((ctx, builder) -> {
            String remaining = builder.getRemaining();
            int start = builder.getStart() + remaining.lastIndexOf(' ') + 1;
            var offset = builder.createOffset(start);
            String token = offset.getRemaining();
            if (registry == null) {
                return token.isEmpty() ? offset.buildFuture()
                        : SharedSuggestionProvider.suggest(MaterialPresets.swapNames(), offset);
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
            var names = token.isEmpty() ? MaterialPresets.themeNames() : MaterialPresets.names();
            return SharedSuggestionProvider.suggest(Stream.concat(names.stream(), roles.stream().map(role -> "@" + role + "=")),
                    offset);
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
        var sample = SampleCapture.capture(source.getLevel(), getId(ctx, "sample"), category(ctx),
                getBlockPos(ctx, "from"), getBlockPos(ctx, "to"));
        registry.register(source.getServer(), sample);
        source.sendSuccess(() -> Component.literal("Captured " + sample.id() + " (" + sample.cells().size() + " blocks)"), false);
        return sample.cells().size();
    }

    private static int listSchematics(CommandSourceStack source) throws IOException {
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
        String filename = getString(ctx, "file");
        var file = SchematicImporter.resolveFile(SchematicImporter.defaultDirectory(), filename);
        var id = explicitId ? getId(ctx, "sample") : SchematicImporter.defaultSampleId(filename);
        var sample = SchematicImporter.importFile(file, id, category);
        registry.register(source.getServer(), sample);
        source.sendSuccess(() -> Component.literal("Imported " + id + " (" + category.getSerializedName()
                + ", " + sample.cells().size() + " blocks)"), false);
        return sample.cells().size();
    }

    private static int place(CommandContext<CommandSourceStack> ctx, SampleRegistry registry,
                             boolean hasRotation, boolean hasMirror, boolean useRules) {
        var source = ctx.getSource();
        Identifier id = getId(ctx, "sample");
        BuildingSample sample = registry.find(source.getServer(), id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + id));
        var rules = useRules ? parseRules(ctx, sample) : List.<Replacement>of();
        var edit = BuildEdits.place(source.getLevel(), sample, getBlockPos(ctx, "origin"),
                new SampleTransform(hasRotation ? rotation(ctx) : Rotation.NONE, hasMirror ? mirror(ctx) : Mirror.NONE),
                rules, actor(source));
        return reportChanges(source, "Placed " + id, edit.changes().size());
    }

    private static int swap(CommandContext<CommandSourceStack> ctx) {
        var source = ctx.getSource();
        var rules = parseRules(ctx, null);
        var edit = BuildEdits.swap(source.getLevel(), getBlockPos(ctx, "from"), getBlockPos(ctx, "to"), rules, actor(source));
        return reportChanges(source, "Swapped region materials", edit.changes().size());
    }

    private static List<Replacement> parseRules(CommandContext<CommandSourceStack> ctx, BuildingSample sample) {
        var rules = new ArrayList<Replacement>();
        for (String token : getString(ctx, "rules").strip().split("\\s+")) {
            String[] pair = token.split("=", -1);
            if (pair.length == 1) {
                if (sample == null && MaterialPresets.isTheme(token)) {
                    throw new IllegalArgumentException("Theme presets require sample roles and are only available during placement");
                }
                rules.add(MaterialPresets.find(token)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown material preset: " + token)));
            } else if (pair.length == 2 && !pair[0].isEmpty() && !pair[1].isEmpty()) {
                rules.add(parseReplacement(ctx.getSource(), sample, pair[0], pair[1]));
            } else {
                throw new IllegalArgumentException("Expected source=target or a named preset: " + token);
            }
        }
        return List.copyOf(rules);
    }

    private static Replacement parseReplacement(CommandSourceStack source, BuildingSample sample, String from, String to) {
        if (from.startsWith("@")) {
            String role = from.substring(1);
            if (sample == null) {
                throw new IllegalArgumentException("Sample roles are only available during placement");
            }
            if (role.isEmpty() || sample.cells().stream().noneMatch(cell -> cell.role().equals(role))) {
                throw new IllegalArgumentException("Unknown role for " + sample.id() + ": " + from);
            }
            if (to.startsWith("%")) {
                var preset = MaterialPresets.find(to.substring(1))
                        .orElseThrow(() -> new IllegalArgumentException("Unknown material preset: " + to));
                return Replacement.forRole(role, preset);
            }
            return Replacement.role(role, block(to));
        }
        if (from.startsWith("#")) {
            var tag = TagKey.create(Registries.BLOCK, identifier(from.substring(1)));
            if (source.registryAccess().lookupOrThrow(Registries.BLOCK).get(tag).isEmpty()) {
                throw new IllegalArgumentException("Unknown block tag: " + from);
            }
            return Replacement.tag(tag, block(to));
        }
        return Replacement.block(block(from), block(to));
    }

    private static Identifier identifier(String text) {
        var id = Identifier.tryParse(text);
        if (text.isEmpty() || id == null || id.getPath().isEmpty()) {
            throw new IllegalArgumentException("Invalid ID: " + text);
        }
        return id;
    }

    private static Block block(String text) {
        return BuiltInRegistries.BLOCK.getOptional(identifier(text))
                .orElseThrow(() -> new IllegalArgumentException("Unknown block: " + text));
    }

    private static Category category(CommandContext<CommandSourceStack> ctx) {
        String name = getString(ctx, "category");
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
