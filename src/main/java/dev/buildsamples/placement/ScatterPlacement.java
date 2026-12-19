package dev.buildsamples.placement;

import dev.buildsamples.api.BuildingSample;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Random;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class ScatterPlacement {
    public static final int MAX_RADIUS = 128;
    public static final int MAX_INSTANCES = 256;
    public static final int MAX_CANDIDATES = 256;

    private ScatterPlacement() {}

    public static boolean matchesKeyword(BuildingSample sample, String keyword) {
        String query = keyword.strip().toLowerCase(Locale.ROOT);
        return !query.isEmpty() && (sample.id().toString().contains(query)
                || sample.category().getSerializedName().contains(query)
                || sample.cells().stream().anyMatch(cell -> cell.role().equalsIgnoreCase(query)));
    }

    public static List<PlacementInstance> plan(List<BuildingSample> candidates, BlockPos center, Settings settings,
                                               Function<BlockPos, OptionalInt> surfaceY) {
        if (candidates.isEmpty() || candidates.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("Scatter requires 1 to " + MAX_CANDIDATES + " candidate samples");
        }
        var samples = candidates.stream().sorted(Comparator.comparing(BuildingSample::id)).toList();
        var random = new Random(settings.seed());
        int radius = settings.radius();
        int width = radius * 2 + 1;
        int[] points = new int[width * width];
        int remaining = 0;
        for (int z = -radius; z <= radius; z++) {
            for (int x = -radius; x <= radius; x++) {
                if (x * x + z * z <= radius * radius) {
                    points[remaining++] = (z + radius) * width + x + radius;
                }
            }
        }
        int distanceSq = settings.minSpacing() * settings.minSpacing();
        var anchors = new ArrayList<BlockPos>(settings.count());
        while (remaining > 0 && anchors.size() < settings.count()) {
            int index = random.nextInt(remaining);
            int point = points[index];
            points[index] = points[--remaining];
            BlockPos anchor = center.offset(point % width - radius, 0, point / width - radius);
            if (anchors.stream().noneMatch(other -> other.distSqr(anchor) < distanceSq)) {
                anchors.add(anchor);
            }
        }
        if (anchors.size() != settings.count()) {
            throw new IllegalArgumentException("Scatter count does not fit this radius and spacing; try a larger area or lower count");
        }
        var lowestOffsets = new IdentityHashMap<BuildingSample, Integer>();
        var result = new ArrayList<PlacementInstance>(anchors.size());
        for (BlockPos anchor : anchors) {
            BuildingSample sample = samples.get(random.nextInt(samples.size()));
            Rotation rotation = settings.randomRotation() ? Rotation.values()[random.nextInt(4)] : Rotation.NONE;
            Mirror mirror = settings.allowMirror() ? Mirror.values()[random.nextInt(3)] : Mirror.NONE;
            BlockPos origin = anchor;
            if (settings.groundSnap()) {
                int y = surfaceY.apply(anchor).orElseThrow(() -> new IllegalArgumentException(
                        "No loaded ground surface near " + anchor.toShortString()));
                int lowest = lowestOffsets.computeIfAbsent(sample, candidate -> candidate.cells().stream()
                        .filter(cell -> !cell.state().isAir()).mapToInt(cell -> cell.offset().getY()).min().orElse(0));
                origin = anchor.atY(y - lowest);
            }
            result.add(new PlacementInstance(sample, origin, new SampleTransform(rotation, mirror)));
        }
        return List.copyOf(result);
    }

    public record Settings(int radius, int count, int minSpacing, boolean randomRotation, boolean allowMirror,
                           boolean groundSnap, long seed) {
        public Settings {
            if (radius < 1 || radius > MAX_RADIUS || count < 1 || count > MAX_INSTANCES
                    || minSpacing < 0 || minSpacing > MAX_RADIUS * 2) {
                throw new IllegalArgumentException("Scatter requires radius 1–" + MAX_RADIUS + ", count 1–"
                        + MAX_INSTANCES + " and spacing 0–" + MAX_RADIUS * 2);
            }
        }
    }
}
