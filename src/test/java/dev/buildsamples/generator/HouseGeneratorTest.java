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
    void allRoofTypesAppearAcrossSeeds() {
        Set<HouseGenerator.Roof> roofs = new HashSet<>();
        for (long seed = 1; seed <= 200; seed++) {
            roofs.add(HouseGenerator.randomHouse(seed).roof());
        }
        assertEquals(HouseGenerator.Roof.values().length, roofs.size());
    }
}
