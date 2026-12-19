package dev.buildsamples.client.ui;

import dev.buildsamples.swap.MaterialPresets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class BlockPickerOptions {
    static final String LABEL = "screen.build_samples.block_picker.";

    enum Scope {
        THEME, WOOD, STONE, ROOF, ROLE, LEAF, FLOWER;

        static Scope forRole(String role) {
            return switch (role) {
                case "wood" -> WOOD;
                case "roof" -> ROOF;
                case "leaf" -> LEAF;
                case "flower" -> FLOWER;
                default -> ROLE;
            };
        }
    }

    record Entry(String value, String blockId, BlockPickerCategory category, Item item, Component label) {}

    private BlockPickerOptions() {}

    static List<Entry> entries(Scope scope) {
        return switch (scope) {
            case THEME -> Presets.THEMES;
            case WOOD -> Presets.WOOD;
            case STONE -> Presets.STONE;
            case ROOF -> RoleBlocks.ROOFS;
            case ROLE -> RoleBlocks.ENTRIES;
            case LEAF -> RoleBlocks.LEAVES;
            case FLOWER -> RoleBlocks.FLOWERS;
        };
    }

    static Entry selected(Scope scope, String value) {
        return value == null ? null : entries(scope).stream().filter(entry -> value.equals(entry.value()))
                .findFirst().orElse(null);
    }

    static List<Entry> inventoryEntries(Scope scope, Iterable<ItemStack> items, FeatureFlagSet features) {
        var byBlock = new LinkedHashMap<String, Entry>();
        for (var stack : items) {
            var entry = fromStack(scope, stack, features);
            if (entry != null) {
                byBlock.putIfAbsent(entry.blockId(), entry);
            }
        }
        return List.copyOf(byBlock.values());
    }

    static Entry heldEntry(Scope scope, ItemStack mainHand, ItemStack offhand, FeatureFlagSet features) {
        var main = fromStack(scope, mainHand, features);
        return main != null ? main : fromStack(scope, offhand, features);
    }

    private static Entry fromStack(Scope scope, ItemStack stack, FeatureFlagSet features) {
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item) || !item.isEnabled(features)) {
            return null;
        }
        var block = item.getBlock();
        if (item != block.asItem() || !block.isEnabled(features)) {
            return null;
        }
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        return switch (scope) {
            case THEME -> null;
            case WOOD -> MaterialPresets.woodFamilyOf(block)
                    .map(family -> entry(family, block, block.getName())).orElse(null);
            case STONE -> MaterialPresets.stoneFamilyOf(block)
                    .map(family -> entry(family, block, block.getName())).orElse(null);
            case ROLE, ROOF -> isExactTarget(block) ? entry(id, block, block.getName()) : null;
            case LEAF, FLOWER -> selected(scope, id);
        };
    }

    private static Entry entry(String value, Block block, Component label) {
        var id = BuiltInRegistries.BLOCK.getKey(block);
        return new Entry(value, id.toString(), BlockPickerCategory.classify(id.getPath()),
                block.asItem(), label);
    }

    private static List<Entry> families(List<String> names) {
        return names.stream().map(name -> MaterialPresets.familyIcon(name)
                        .map(block -> entry(name, block, block.getName())).orElse(null))
                .filter(Objects::nonNull).toList();
    }

    private static boolean isExactTarget(Block block) {
        var state = block.defaultBlockState();
        return block.asItem() instanceof BlockItem item && item.getBlock() == block
                && !state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && !state.hasProperty(BlockStateProperties.BED_PART);
    }

    private static final class Presets {
        static final List<Entry> THEMES = MaterialPresets.themeNames().stream()
                .map(name -> MaterialPresets.find(name)
                        .flatMap(rule -> rule.replace(Blocks.STONE.defaultBlockState(), "wall"))
                        .map(state -> entry(name, state.getBlock(), Component.translatable("theme.build_samples." + name)))
                        .orElse(null))
                .filter(Objects::nonNull).toList();
        static final List<Entry> WOOD = families(MaterialPresets.woodFamilies());
        static final List<Entry> STONE = families(MaterialPresets.stoneFamilies());
    }

    private static final class RoleBlocks {
        static final List<Entry> LEAVES = foliage(LeavesBlock.class);
        static final List<Entry> FLOWERS = foliage(FlowerBlock.class);
        static final List<Entry> ENTRIES = Stream.concat(
                BuiltInRegistries.BLOCK.stream()
                        .filter(BlockPickerOptions::isExactTarget)
                        .map(block -> entry(BuiltInRegistries.BLOCK.getKey(block).toString(), block, block.getName()))
                        .sorted(Comparator.comparing(Entry::blockId)),
                Stream.concat(Presets.WOOD.stream(), Presets.STONE.stream())
                        .map(family -> new Entry(family.value(), family.blockId(), family.category(), family.item(),
                                Component.translatable(LABEL + "family", family.label())))).toList();
        static final List<Entry> ROOFS = Stream.concat(ENTRIES.stream(), MaterialPresets.roofFamilies().stream()
                .filter(name -> MaterialPresets.familyIcon(name).isEmpty())
                .flatMap(name -> MaterialPresets.roofFamilyIcon(name).stream()
                        .map(block -> entry(name, block, Component.translatable(LABEL + "family", block.getName())))))
                .toList();

        private static List<Entry> foliage(Class<? extends Block> type) {
            return BuiltInRegistries.BLOCK.stream().filter(type::isInstance).filter(BlockPickerOptions::isExactTarget)
                    .map(block -> {
                        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                        return new Entry(id, id, BlockPickerCategory.FOLIAGE, block.asItem(), block.getName());
                    }).sorted(Comparator.comparing(Entry::blockId)).toList();
        }
    }
}
