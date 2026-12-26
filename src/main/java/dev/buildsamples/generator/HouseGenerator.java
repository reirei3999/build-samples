package dev.buildsamples.generator;

import java.util.*;

/**
 * House generator core: floor plan -> bay-pattern walls -> height-map roof.
 * Pure Java with no Minecraft dependency, so it can be unit tested and
 * rendered outside the game. Design: bay width 3, floor height 5, room
 * edges in bay increments, window density by compass direction, roofs
 * (gable/hip/shed/flat/mansard/cross-gable) from a height map.
 * Output cells carry roles; block choice happens in HouseSampleFactory.
 */
public final class HouseGenerator {
    public static final int BAY = 3;
    public static final int FLOOR_H = 5;

    private HouseGenerator() {}

    /** Generate and validate a random house from a seed. */
    public static List<Cell> generate(long seed) {
        return generate(Spec.random(seed));
    }

    /** Generate and validate a house from explicit options (UI / network). */
    public static List<Cell> generate(Spec spec) {
        House house = house(spec);
        List<Cell> cells = generate(house);
        validate(house, cells);
        return cells;
    }

    /**
     * Fully resolved generator options. The seed decides the floor plan;
     * roof, floors and extras can be overridden afterwards (the UI does
     * this), and the same spec always produces the same house on the
     * client preview and on the server.
     */
    public record Spec(long seed, Roof roof, int floors, boolean foundation, boolean porch, boolean chimney,
                       boolean interior, boolean stairs) {
        public Spec {
            if (roof == null) throw new IllegalArgumentException("roof is required");
            if (floors < 1 || floors > 3) throw new IllegalArgumentException("floors must be 1-3: " + floors);
        }

        /** The options a bare seed produces (what /buildsamples house uses). */
        public static Spec random(long seed) {
            House house = randomHouse(seed);
            return new Spec(seed, house.roof, house.floors, house.foundation, house.porch, house.chimney,
                    house.interior, house.stairs);
        }

        public Spec withSeed(long nextSeed) {
            return new Spec(nextSeed, roof, floors, foundation, porch, chimney, interior, stairs);
        }
    }

    /** Build the house for a spec: seed floor plan plus option overrides. */
    public static House house(Spec spec) {
        House house = randomHouse(spec.seed());
        house.roof = spec.roof();
        house.foundation = spec.foundation();
        house.porch = spec.porch();
        house.chimney = spec.chimney();
        house.interior = spec.interior();
        house.stairs = spec.stairs();
        if (spec.floors() != house.floors) {
            int top = house.floors - 1;
            List<Room> topRooms = house.rooms.stream().filter(room -> room.floor == top).toList();
            house.rooms.removeIf(room -> room.floor >= spec.floors());
            for (int floor = house.floors; floor < spec.floors(); floor++) {
                for (Room room : topRooms) {
                    house.rooms.add(new Room(room.bx, room.bz, room.bw, room.bd, floor));
                }
            }
            house.floors = spec.floors();
        }
        return house;
    }

    public record Cell(int x, int y, int z, String role) {}
    record Room(int bx, int bz, int bw, int bd, int floor) {} // in bay units

    public enum Roof { GABLE, HIP, SHED, FLAT, MANSARD, CROSS_GABLE }

    public static final class House {
        List<Room> rooms = new ArrayList<>();
        int floors;
        Roof roof;
        boolean foundation = true;
        boolean porch = true;
        boolean chimney = false;
        boolean interior = true;
        boolean stairs = true;
        long seed;

        public int floors() { return floors; }
        public Roof roof() { return roof; }
        public long seed() { return seed; }
        public boolean foundation() { return foundation; }
        public boolean porch() { return porch; }
        public boolean chimney() { return chimney; }
        public boolean interior() { return interior; }
        public boolean stairs() { return stairs; }
    }


    public static House randomHouse(long seed) {
        Random r = new Random(seed * 0x9E3779B97F4A7C15L);
        House h = new House();
        h.seed = seed;
        h.floors = 1 + r.nextInt(2); // prototype: 1-2 floors
        h.roof = Roof.values()[r.nextInt(Roof.values().length)];
        h.foundation = r.nextBoolean();
        h.chimney = r.nextInt(3) == 0;
        // main room 2-4 bays wide, 2-3 deep
        int mw = 2 + r.nextInt(3), md = 2 + r.nextInt(2);
        for (int f = 0; f < h.floors; f++)
            h.rooms.add(new Room(0, 0, mw, md, f));
        // optional wing on ground floor (L shape), upper floor may follow
        if (r.nextBoolean()) {
            int ww = 1 + r.nextInt(2), wd = 1 + r.nextInt(2);
            int wx = r.nextBoolean() ? mw : -ww;
            int wz = md - wd;
            for (int f = 0; f < h.floors; f++)
                if (f == 0 || r.nextBoolean())
                    h.rooms.add(new Room(wx, wz, ww, wd, f));
        }
        return h;
    }

    // footprint in block coords for a floor: set of "x,z"
    static Set<Long> footprint(House h, int floor) {
        Set<Long> fp = new HashSet<>();
        for (Room rm : h.rooms) if (rm.floor == floor)
            for (int x = rm.bx * BAY; x < (rm.bx + rm.bw) * BAY + 1; x++)
                for (int z = rm.bz * BAY; z < (rm.bz + rm.bd) * BAY + 1; z++)
                    fp.add(key(x, z));
        return fp;
    }
    static long key(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }
    static int kx(long k) { return (int) (k >> 32); }
    static int kz(long k) { return (int) k; }

    public static List<Cell> generate(House h) {
        Random r = new Random(h.seed * 31 + 7);
        Map<String, Cell> map = new LinkedHashMap<>();
        Set<Long> ground = footprint(h, 0);
        int minX = ground.stream().mapToInt(HouseGenerator::kx).min().orElse(0);
        int maxX = ground.stream().mapToInt(HouseGenerator::kx).max().orElse(0);
        int minZ = ground.stream().mapToInt(HouseGenerator::kz).min().orElse(0);
        int maxZ = ground.stream().mapToInt(HouseGenerator::kz).max().orElse(0);

        // foundation: footprint dilated by 1, y=-1
        if (h.foundation) {
            for (long k : dilate(ground))
                put(map, kx(k), -1, kz(k), "foundation");
        }
        // floor slab y=0
        for (long k : ground) put(map, kx(k), 0, kz(k), "floor");

        // doors: choose door bays on south wall (z=maxZ) and maybe east
        Set<Long> doorCells = new HashSet<>();
        // walls per floor
        for (int f = 0; f < h.floors; f++) {
            Set<Long> fp = footprint(h, f);
            int y0 = f * FLOOR_H;
            // ceiling / next floor slab
            if (f < h.floors - 1)
                for (long k : fp) put(map, kx(k), y0 + FLOOR_H, kz(k), "floor");
            // perimeter cells
            for (long k : fp) {
                int x = kx(k), z = kz(k);
                boolean edgeS = !fp.contains(key(x, z + 1));
                boolean edgeN = !fp.contains(key(x, z - 1));
                boolean edgeE = !fp.contains(key(x + 1, z));
                boolean edgeW = !fp.contains(key(x - 1, z));
                if (!edgeS && !edgeN && !edgeE && !edgeW) continue;
                boolean corner = (edgeS || edgeN) && (edgeE || edgeW);
                // bay position along wall: center of bay is where coord % BAY == 1 (relative)
                for (int y = 1; y < FLOOR_H; y++) {
                    String role = "wall";
                    if (y == FLOOR_H - 1) role = "beam";       // top line, continuous
                    else if (y == 1) role = "skirt";            // bottom line, continuous
                    else if (corner) role = "pillar";
                    else {
                        // window in bay center, density by direction
                        boolean bayCenterX = Math.floorMod(x - minX, BAY) == 1;
                        boolean bayCenterZ = Math.floorMod(z - minZ, BAY) == 1;
                        double p = edgeS ? 0.85 : edgeE || edgeW ? 0.55 : 0.3;
                        boolean center = (edgeS || edgeN) ? bayCenterX : bayCenterZ;
                        if (center && y >= 2 && y <= 3 && r.nextDouble() < p) role = "window";
                    }
                    put(map, x, y0 + y, z, role);
                }
            }
            // interior walls between rooms on same floor: skip in prototype (rooms merged)
        }

        // door: pick a south bay center on ground floor
        List<Integer> southBays = new ArrayList<>();
        for (int x = minX + 1; x < maxX; x += BAY)
            if (ground.contains(key(x, maxZ)) && ground.contains(key(x, maxZ - 1)))
                southBays.add(x);
        int doorX = southBays.isEmpty() ? minX + 1 : southBays.get(r.nextInt(southBays.size()));
        for (int y = 1; y <= 2; y++) put(map, doorX, y, maxZ, "door");
        doorCells.add(key(doorX, maxZ));
        // porch
        if (h.porch) {
            for (int dx = -1; dx <= 1; dx++) {
                put(map, doorX + dx, 0, maxZ + 1, "floor");
                put(map, doorX + dx, 0, maxZ + 2, "floor");
                put(map, doorX + dx, 3, maxZ + 2, "roof");
            }
            put(map, doorX - 1, 1, maxZ + 2, "pillar");
            put(map, doorX - 1, 2, maxZ + 2, "pillar");
            put(map, doorX + 1, 1, maxZ + 2, "pillar");
            put(map, doorX + 1, 2, maxZ + 2, "pillar");
            for (int dx = -1; dx <= 1; dx++) put(map, doorX + dx, 3, maxZ + 1, "roof");
        }

        // interior walls and stairs (automatic candidate; can be toggled off in the UI)
        if (h.stairs) {
            addStairs(h, map);
        }
        if (h.interior) {
            addInteriorWalls(h, map, r, doorX, maxZ);
        }

        // roof via height map over every exposed footprint, dilated by 1 (eaves).
        // A ground-floor wing with no floor above gets its own lower roof instead
        // of leaving the ceiling slab bare; eaves stop at the upper walls.
        Map<Long, Integer> topHeight = Map.of();
        int topRoofY = h.floors * FLOOR_H;
        for (int f = 0; f < h.floors; f++) {
            Set<Long> fp = footprint(h, f);
            Set<Long> above = f + 1 < h.floors ? footprint(h, f + 1) : Set.of();
            Set<Long> exposed = new HashSet<>(fp);
            exposed.removeAll(above);
            if (exposed.isEmpty()) continue;
            Set<Long> roofFp = dilate(exposed);
            roofFp.removeAll(above);
            int roofY = (f + 1) * FLOOR_H;
            Map<Long, Integer> height = roofHeights(h, exposed, roofFp);
            if (f == h.floors - 1) topHeight = height;
            for (Map.Entry<Long, Integer> e : height.entrySet()) {
                int x = kx(e.getKey()), z = kz(e.getKey());
                // a wing roof stays below the upper floor's eaves
                int hh = f < h.floors - 1 ? Math.min(e.getValue(), 3) : e.getValue();
                put(map, x, roofY + hh, z, "roof");
                // gable wall fill: perimeter cell under the roof. Bay-center
                // cells get a window just under the roof line, so a tall
                // shed/gable face keeps the bay rhythm instead of going blank.
                if (exposed.contains(e.getKey()) && hh > 0 && isPerimeter(exposed, x, z)) {
                    boolean edgeNS = !exposed.contains(key(x, z + 1)) || !exposed.contains(key(x, z - 1));
                    boolean bayCenter = edgeNS
                            ? Math.floorMod(x - minX, BAY) == 1
                            : Math.floorMod(z - minZ, BAY) == 1;
                    for (int y = 1; y <= hh; y++) {
                        String k = x + "," + (roofY + y - 1) + "," + z;
                        if (map.containsKey(k) && !map.get(k).role.equals("floor")) continue;
                        // two rows tall, one below the roof line so the eave
                        // does not hide it
                        String role = bayCenter && hh >= 4 && y >= hh - 2 && y <= hh - 1
                                ? "window" : "gable";
                        put(map, x, roofY + y - 1, z, role);
                    }
                }
            }
        }
        // chimney
        if (h.chimney) {
            int cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
            int base = topRoofY + topHeight.getOrDefault(key(cx, cz), 0);
            for (int y = base; y <= base + 2; y++) put(map, cx, y, cz, "chimney");
        }
        return new ArrayList<>(map.values());
    }

    static boolean isPerimeter(Set<Long> fp, int x, int z) {
        return !fp.contains(key(x + 1, z)) || !fp.contains(key(x - 1, z))
            || !fp.contains(key(x, z + 1)) || !fp.contains(key(x, z - 1));
    }

    static Set<Long> dilate(Set<Long> fp) {
        Set<Long> out = new HashSet<>(fp);
        for (long k : fp) {
            int x = kx(k), z = kz(k);
            out.add(key(x + 1, z)); out.add(key(x - 1, z));
            out.add(key(x, z + 1)); out.add(key(x, z - 1));
            out.add(key(x + 1, z + 1)); out.add(key(x - 1, z - 1));
            out.add(key(x + 1, z - 1)); out.add(key(x - 1, z + 1));
        }
        return out;
    }

    /**
     * Straight stair along the main room's north wall, rising eastward one
     * block per step over the 5-block floor height. The ceiling slab above
     * the run is opened so the stair can actually be climbed; the top step
     * lands flush with the upper floor. Same position on every floor.
     */
    static void addStairs(House h, Map<String, Cell> map) {
        Room main = h.rooms.stream().filter(room -> room.floor == 0).findFirst().orElse(null);
        if (main == null) {
            return;
        }
        int x0 = main.bx * BAY + 1;
        int z = main.bz * BAY + 1;
        for (int f = 0; f < h.floors - 1; f++) {
            int y0 = f * FLOOR_H;
            for (int i = 0; i < FLOOR_H; i++) {
                // open the slab above the run for headroom (top step replaces it)
                map.remove((x0 + i) + "," + (y0 + FLOOR_H) + "," + z);
                put(map, x0 + i, y0 + 1 + i, z, "stair");
            }
        }
    }

    /**
     * Interior walls on bay boundaries: one vertical and (when the house is
     * deep enough) one horizontal line per floor, each with a 1x2 opening.
     * Walls only run where both sides are inside the footprint, and never
     * overwrite exterior walls, doors, windows or the stair run.
     */
    static void addInteriorWalls(House h, Map<String, Cell> map, Random r, int doorX, int maxZ) {
        Room main = h.rooms.stream().filter(room -> room.floor == 0).findFirst().orElse(null);
        if (main == null) {
            return;
        }
        int stairX0 = main.bx * BAY + 1;
        int stairZ = main.bz * BAY + 1;
        for (int f = 0; f < h.floors; f++) {
            Set<Long> fp = footprint(h, f);
            int y0 = f * FLOOR_H;
            int fMinX = fp.stream().mapToInt(HouseGenerator::kx).min().orElse(0);
            int fMaxX = fp.stream().mapToInt(HouseGenerator::kx).max().orElse(0);
            int fMinZ = fp.stream().mapToInt(HouseGenerator::kz).min().orElse(0);
            int fMaxZ = fp.stream().mapToInt(HouseGenerator::kz).max().orElse(0);
            // vertical wall at a bay boundary, leaving at least one bay each side
            List<Integer> vLines = new ArrayList<>();
            for (int x = fMinX + BAY; x <= fMaxX - BAY; x += BAY) {
                vLines.add(x);
            }
            if (!vLines.isEmpty()) {
                int x = vLines.get(r.nextInt(vLines.size()));
                List<Integer> span = new ArrayList<>();
                for (int z = fMinZ; z <= fMaxZ; z++) {
                    if (fp.contains(key(x - 1, z)) && fp.contains(key(x + 1, z))) {
                        span.add(z);
                    }
                }
                int opening = span.isEmpty() ? Integer.MIN_VALUE : span.get(r.nextInt(span.size()));
                for (int z : span) {
                    if (h.stairs && z == stairZ && x >= stairX0 && x < stairX0 + FLOOR_H) {
                        continue; // keep the stair run and its headroom clear
                    }
                    for (int y = 1; y < FLOOR_H; y++) {
                        if (z == opening && y <= 2) {
                            continue; // doorway opening, lintel above
                        }
                        putInterior(map, x, y0 + y, z);
                    }
                }
            }
            // horizontal wall when there is room for one bay each side
            List<Integer> hLines = new ArrayList<>();
            for (int z = fMinZ + BAY; z <= fMaxZ - BAY; z += BAY) {
                if (z != stairZ) {
                    hLines.add(z);
                }
            }
            if (!hLines.isEmpty() && r.nextBoolean()) {
                int z = hLines.get(r.nextInt(hLines.size()));
                List<Integer> span = new ArrayList<>();
                for (int x = fMinX; x <= fMaxX; x++) {
                    if (fp.contains(key(x, z - 1)) && fp.contains(key(x, z + 1))) {
                        span.add(x);
                    }
                }
                int opening = span.isEmpty() ? Integer.MIN_VALUE : span.get(r.nextInt(span.size()));
                for (int x : span) {
                    if (f == 0 && x == doorX && z == maxZ) {
                        continue;
                    }
                    for (int y = 1; y < FLOOR_H; y++) {
                        if (x == opening && y <= 2) {
                            continue;
                        }
                        putInterior(map, x, y0 + y, z);
                    }
                }
            }
        }
    }

    private static void putInterior(Map<String, Cell> map, int x, int y, int z) {
        // never overwrite exterior walls, doors, windows or stairs
        map.putIfAbsent(x + "," + y + "," + z, new Cell(x, y, z, "interior_wall"));
    }

    static Map<Long, Integer> roofHeights(House h, Set<Long> top, Set<Long> roofFp) {
        Map<Long, Integer> height = new HashMap<>();
        int minX = roofFp.stream().mapToInt(HouseGenerator::kx).min().orElse(0);
        int maxX = roofFp.stream().mapToInt(HouseGenerator::kx).max().orElse(0);
        int minZ = roofFp.stream().mapToInt(HouseGenerator::kz).min().orElse(0);
        int maxZ = roofFp.stream().mapToInt(HouseGenerator::kz).max().orElse(0);
        boolean ridgeAlongX = (maxX - minX) >= (maxZ - minZ);
        for (long k : roofFp) {
            int x = kx(k), z = kz(k);
            int distEdge = distanceToOutside(roofFp, x, z);
            int hh = switch (h.roof) {
                case HIP -> distEdge;
                case GABLE -> ridgeAlongX ? Math.min(z - minZ, maxZ - z)
                                          : Math.min(x - minX, maxX - x);
                // cap by the shorter span, else a long L-shaped footprint
                // grows a spire where the two ridges cross
                case CROSS_GABLE -> Math.min(
                        Math.max(Math.min(z - minZ, maxZ - z),
                                 Math.min(x - minX, maxX - x) - 1),
                        Math.min(maxX - minX, maxZ - minZ) / 2);
                case SHED -> (z - minZ) / 2;
                case FLAT -> (distEdge == 0 ? 1 : 0);
                // steep lower slope, then a shallow cap: reads as mansard,
                // not as a flattened hip
                case MANSARD -> distEdge == 0 ? 0 : distEdge == 1 ? 2 : 3 + (distEdge - 2) / 2;
            };
            height.put(k, Math.max(0, hh));
        }
        return height;
    }

    static int distanceToOutside(Set<Long> fp, int x, int z) {
        int d = 0;
        while (true) {
            boolean ok = true;
            for (int dx = -d; dx <= d && ok; dx++)
                for (int dz = -d; dz <= d; dz++)
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == d && !fp.contains(key(x + dx, z + dz))) { ok = false; break; }
            if (!ok) return d - 1 < 0 ? 0 : d - 1;
            d++;
            if (d > 64) return d;
        }
    }

    static void put(Map<String, Cell> map, int x, int y, int z, String role) {
        map.put(x + "," + y + "," + z, new Cell(x, y, z, role));
    }

    public static void validate(House h, List<Cell> cells) {
        Set<String> seen = new HashSet<>();
        for (Cell c : cells) {
            String k = c.x + "," + c.y + "," + c.z;
            if (!seen.add(k)) throw new IllegalStateException("duplicate cell " + k);
        }
        long doors = cells.stream().filter(c -> c.role.equals("door")).count();
        if (doors < 2) throw new IllegalStateException("no door seed=" + h.seed);
        long roofs = cells.stream().filter(c -> c.role.equals("roof")).count();
        if (roofs == 0) throw new IllegalStateException("no roof seed=" + h.seed);
        // every exposed footprint cell (incl. a one-storey wing) has a roof above it
        Map<String, String> roleAt = new HashMap<>();
        for (Cell c : cells) roleAt.put(c.x + "," + c.y + "," + c.z, c.role);
        for (int f = 0; f < h.floors; f++) {
            Set<Long> exposed = footprint(h, f);
            if (f + 1 < h.floors) exposed.removeAll(footprint(h, f + 1));
            for (long k : exposed) {
                boolean covered = false;
                for (int y = (f + 1) * FLOOR_H; y <= (f + 1) * FLOOR_H + 8 && !covered; y++) {
                    String role = roleAt.get(kx(k) + "," + y + "," + kz(k));
                    covered = "roof".equals(role) || "chimney".equals(role);
                }
                if (!covered)
                    throw new IllegalStateException("exposed cell without roof seed=" + h.seed
                            + " floor=" + f + " x=" + kx(k) + " z=" + kz(k));
            }
        }
    }

}
