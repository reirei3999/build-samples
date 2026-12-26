package dev.buildsamples.generator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HouseGeneratorTest {
    @Test
    void twoHundredSeedsGenerateValidHouses() {
        for (long seed = 1; seed <= 200; seed++) {
            var cells = HouseGenerator.generate(seed);
            assertFalse(cells.isEmpty(), "seed " + seed);
            Set<String> seen = new HashSet<>();
            for (var cell : cells) {
                assertTrue(seen.add(cell.x() + "," + cell.y() + "," + cell.z()),
                        "duplicate cell seed " + seed);
            }
            assertTrue(cells.stream().anyMatch(c -> c.role().equals("door")), "door seed " + seed);
            assertTrue(cells.stream().anyMatch(c -> c.role().equals("roof")), "roof seed " + seed);
        }
    }

    @Test
    void sameSeedGeneratesSameHouse() {
        assertEquals(HouseGenerator.generate(20261225L), HouseGenerator.generate(20261225L));
    }

    @Test
    void specOverridesGenerateValidHouses() {
        for (long seed = 1; seed <= 50; seed++) {
            for (var roof : HouseGenerator.Roof.values()) {
                for (int floors = 1; floors <= 3; floors++) {
                    var spec = new HouseGenerator.Spec(seed, roof, floors, true, true, true, true, true);
                    var cells = HouseGenerator.generate(spec);
                    assertTrue(cells.stream().anyMatch(c -> c.role().equals("door")), spec.toString());
                    assertTrue(cells.stream().anyMatch(c -> c.role().equals("chimney")), spec.toString());
                    assertEquals(cells, HouseGenerator.generate(spec), "deterministic " + spec);
                }
            }
            var bare = new HouseGenerator.Spec(seed, HouseGenerator.Roof.FLAT, 1, false, false, false, false, false);
            var cells = HouseGenerator.generate(bare);
            assertTrue(cells.stream().noneMatch(c -> c.role().equals("foundation")), "seed " + seed);
            assertTrue(cells.stream().noneMatch(c -> c.role().equals("chimney")), "seed " + seed);
            assertTrue(cells.stream().noneMatch(c -> c.role().equals("interior_wall")), "seed " + seed);
            assertTrue(cells.stream().noneMatch(c -> c.role().equals("stair")), "seed " + seed);
        }
    }

    @Test
    void stairsConnectFloorsAndInteriorWallsDivide() {
        for (long seed = 1; seed <= 50; seed++) {
            for (int floors = 2; floors <= 3; floors++) {
                var spec = new HouseGenerator.Spec(seed, HouseGenerator.Roof.GABLE, floors,
                        true, true, false, true, true);
                var cells = HouseGenerator.generate(spec);
                var stairs = cells.stream().filter(c -> c.role().equals("stair")).toList();
                assertEquals(5 * (floors - 1), stairs.size(), spec.toString());
                // each flight ascends one block per step eastward
                for (int f = 0; f < floors - 1; f++) {
                    int y0 = f * HouseGenerator.FLOOR_H;
                    var flight = stairs.stream()
                            .filter(c -> c.y() > y0 && c.y() <= y0 + HouseGenerator.FLOOR_H)
                            .sorted(java.util.Comparator.comparingInt(HouseGenerator.Cell::y)).toList();
                    assertEquals(5, flight.size(), spec.toString());
                    for (int i = 1; i < flight.size(); i++) {
                        assertEquals(flight.get(i - 1).x() + 1, flight.get(i).x(), spec.toString());
                        assertEquals(flight.get(i - 1).z(), flight.get(i).z(), spec.toString());
                    }
                    // slab above the run is opened (no floor cell over the steps)
                    var floorCells = new java.util.HashSet<String>();
                    cells.stream().filter(c -> c.role().equals("floor"))
                            .forEach(c -> floorCells.add(c.x() + "," + c.y() + "," + c.z()));
                    for (var step : flight) {
                        assertFalse(floorCells.contains(step.x() + "," + (y0 + HouseGenerator.FLOOR_H)
                                + "," + step.z()), "slab blocks stair " + spec);
                    }
                }
                assertTrue(cells.stream().anyMatch(c -> c.role().equals("interior_wall")), spec.toString());
            }
        }
    }

    @Test
    void randomSpecMatchesBareSeed() {
        for (long seed : new long[] {1, 42, 20261225L, -7}) {
            assertEquals(HouseGenerator.generate(seed),
                    HouseGenerator.generate(HouseGenerator.Spec.random(seed)));
        }
    }

    @Test
    void allRoofTypesAppearAcrossSeeds() {
        Set<HouseGenerator.Roof> roofs = new HashSet<>();
        for (long seed = 1; seed <= 200; seed++) {
            roofs.add(HouseGenerator.randomHouse(seed).roof());
        }
        assertEquals(HouseGenerator.Roof.values().length, roofs.size());
    }
}
