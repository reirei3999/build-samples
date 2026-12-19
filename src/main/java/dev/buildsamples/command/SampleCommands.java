package dev.buildsamples.command;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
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
import dev.buildsamples.api.BuildingSample;
import dev.buildsamples.api.BuildingSample.Category;
import dev.buildsamples.history.EditHistory;
import dev.buildsamples.network.ServerNetworkHandler;
import dev.buildsamples.placement.BuildEdits;
import dev.buildsamples.placement.SampleCapture;
import dev.buildsamples.placement.SampleTransform;
import dev.buildsamples.registry.SampleRegistry;
import dev.buildsamples.swap.MaterialPresets;
import dev.buildsamples.swap.Replacement;
import dev.buildsamples.swap.ReplacementParser;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class SampleCommands {
    private static final Map<String, Rotation> ROTATIONS = Map.of(
            "0", Rotation.NONE, "90", Rotation.CLOCKWISE_90, "180", Rotation.CLOCKWISE_180,
            "270", Rotation.COUNTERCLOCKWISE_90);
    private static final Map<String, Mirror> MIRRORS = Map.of(
            "none", Mirror.NONE, "x", Mirror.FRONT_BACK, "z", Mirror.LEFT_RIGHT);

    private SampleCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, SampleRegistry registry) {
        register(dispatcher, registry, new EditHistory());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, SampleRegistry registry,
                                EditHistory history) {
        dispatcher.register(literal("buildsamples")
                .then(literal("list")
                        .executes(ctx -> list(ctx.getSource(), registry, null))
                        .then(category().executes(ctx -> run(ctx, () -> list(ctx.getSource(), registry, category(ctx))))))
                .then(literal("presets")
                        .executes(ctx -> presets(ctx.getSource(), ""))
                        .then(argument("prefix", word()).executes(ctx -> presets(ctx.getSource(), getString(ctx, "prefix")))))
                .then(literal("capture").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(argument("sample", id())
                                .then(category().then(argument("from", blockPos()).then(argument("to", blockPos())
                                        .executes(ctx -> run(ctx, () -> capture(ctx, registry))))))))
                .then(literal("place").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(placeArguments(registry, history)))
                .then(literal("swap").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(argument("from", blockPos()).then(argument("to", blockPos()).then(rules()
                                .executes(ctx -> run(ctx, () -> swap(ctx, history)))))))
                .then(literal("undo").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(ctx -> run(ctx, () -> historyAction(ctx.getSource(), history, false))))
                .then(literal("redo").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(ctx -> run(ctx, () -> historyAction(ctx.getSource(), history, true)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Identifier> placeArguments(
            SampleRegistry registry, EditHistory history) {
        var origin = placement(argument("origin", blockPos()), registry, history, false, false);
        var rotation = placement(argument("rotation", word()), registry, history, true, false)
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(ROTATIONS.keySet(), builder));
        var mirror = placement(argument("mirror", word()), registry, history, true, true)
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MIRRORS.keySet(), builder));
        return argument("sample", id())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                        registry.list(ctx.getSource().getServer()).stream().map(sample -> sample.id().toString()), builder))
                .then(origin.then(rotation.then(mirror)));
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> placement(
            RequiredArgumentBuilder<CommandSourceStack, T> node, SampleRegistry registry, EditHistory history,
            boolean hasRotation, boolean hasMirror) {
        return node.executes(ctx -> run(ctx, () -> place(ctx, registry, history, hasRotation, hasMirror, false)))
                .then(literal("with").then(rules().executes(ctx ->
                        run(ctx, () -> place(ctx, registry, history, hasRotation, hasMirror, true)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> category() {
        return argument("category", word()).suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                Arrays.stream(Category.values()).map(Category::getSerializedName), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> rules() {
        return argument("rules", greedyString()).suggests((ctx, builder) -> {
            int start = builder.getStart() + builder.getRemaining().lastIndexOf(' ') + 1;
            var offset = builder.createOffset(start);
            return offset.getRemaining().isEmpty() ? offset.buildFuture()
                    : SharedSuggestionProvider.suggest(MaterialPresets.names(), offset);
        });
    }

    private static int list(CommandSourceStack source, SampleRegistry registry, Category category) {
        var samples = registry.list(source.getServer()).stream()
                .filter(sample -> category == null || sample.category() == category).toList();
        return show(source, "Samples", samples.stream()
                .map(sample -> sample.id() + " (" + sample.category().getSerializedName() + ")").toList());
    }

    private static int presets(CommandSourceStack source, String prefix) {
        var names = MaterialPresets.names().stream().filter(name -> name.startsWith(prefix)).toList();
        return show(source, "Material presets; filter by a more specific prefix", names);
    }

    private static int show(CommandSourceStack source, String label, List<String> entries) {
        int count = Math.min(24, entries.size());
        String content = count == 0 ? "none" : String.join(", ", entries.subList(0, count));
        String rest = count < entries.size() ? " (and " + (entries.size() - count) + " more)" : "";
        source.sendSuccess(() -> Component.literal(label + ": " + content + rest), false);
        return entries.size();
    }

    private static int capture(CommandContext<CommandSourceStack> ctx, SampleRegistry registry) {
        var source = ctx.getSource();
        var sample = SampleCapture.capture(source.getLevel(), getId(ctx, "sample"), category(ctx),
                getBlockPos(ctx, "from"), getBlockPos(ctx, "to"));
        registry.register(source.getServer(), sample);
        ServerNetworkHandler.broadcastSamples(source.getServer());
        source.sendSuccess(() -> Component.literal("Captured " + sample.id() + " (" + sample.cells().size() + " blocks)"), false);
        return sample.cells().size();
    }

    private static int place(CommandContext<CommandSourceStack> ctx, SampleRegistry registry, EditHistory history,
                             boolean hasRotation, boolean hasMirror, boolean useRules) {
        var source = ctx.getSource();
        Identifier id = getId(ctx, "sample");
        BuildingSample sample = registry.find(source.getServer(), id)
                .orElseThrow(() -> new IllegalArgumentException("Unknown sample: " + id));
        var rules = useRules
                ? ReplacementParser.parse(getString(ctx, "rules"), sample, source.registryAccess())
                : List.<Replacement>of();
        var edit = BuildEdits.place(source.getLevel(), sample, getBlockPos(ctx, "origin"),
                new SampleTransform(hasRotation ? rotation(ctx) : Rotation.NONE, hasMirror ? mirror(ctx) : Mirror.NONE),
                rules, actor(source));
        recordHistory(source, history, edit, "Place " + id);
        return reportChanges(source, "Placed " + id, edit.changes().size());
    }

    private static int swap(CommandContext<CommandSourceStack> ctx, EditHistory history) {
        var source = ctx.getSource();
        var rules = ReplacementParser.parse(getString(ctx, "rules"), null, source.registryAccess());
        var edit = BuildEdits.swap(source.getLevel(), getBlockPos(ctx, "from"), getBlockPos(ctx, "to"), rules, actor(source));
        recordHistory(source, history, edit, "Swap region");
        return reportChanges(source, "Swapped region materials", edit.changes().size());
    }

    private static int historyAction(CommandSourceStack source, EditHistory history, boolean redo) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            throw new IllegalArgumentException("Undo/redo must be run by a player");
        }
        EditHistory.Result result = redo
                ? history.redo(source.getServer(), player.getUUID())
                : history.undo(source.getServer(), player.getUUID());
        ServerNetworkHandler.syncPlayer(player);
        String verb = redo ? "Redid " : "Undid ";
        return reportChanges(source, verb + result.label(), result.changedBlocks());
    }

    private static void recordHistory(CommandSourceStack source, EditHistory history,
                                      dev.buildsamples.api.BuildEditEvents.Edit edit, String label) {
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            history.record(player.getUUID(), source.getLevel().dimension(), edit, label);
            ServerNetworkHandler.syncPlayer(player);
        }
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

    private static int run(CommandContext<CommandSourceStack> ctx, Supplier<Integer> action) {
        try {
            return action.get();
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
    }
}
