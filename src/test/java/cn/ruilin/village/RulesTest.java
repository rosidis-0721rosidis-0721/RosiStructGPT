package cn.ruilin.village;

import static cn.ruilin.village.Encounter.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;

class RulesTest {
    @TempDir Path dir;

    static Profile profile() {
        return Profile.read(
                "test:actor",
                Map.of(
                        "max-revivals",
                        2,
                        "health-step",
                        20,
                        "damage-step",
                        1,
                        "core",
                        List.of("1 0 0", "2 0 0", "3 0 0"),
                        "unlock-after",
                        List.of(1, 2, 3),
                        "costs",
                        Map.of("GOLD_INGOT", 2, "DIAMOND", 1),
                        "recall-lines",
                        List.of("A", "B")));
    }

    @Test
    void unlockOnWinAndKeepProgress() throws Exception {
        var p = profile();
        var a = new Encounter(UUID.randomUUID(), new Point(-10, 80, -10), p);
        for (int i = 0; i <= 2; i++) {
            assertTrue(a.protect());
            assertEquals(i, a.wins());
            assertEquals(p.hp() + 20 * i, a.health(false));
            assertEquals(p.damage() + i, a.damage());
            for (int k = 1; k <= 3; k++)
                assertEquals(k > i, a.sealed(a.center.plus(new Point(0, 0, -k))));
            a.round.reset(true);
            a.save(dir, true);
            a = Encounter.load(a.file(dir), Map.of(p.id(), p));
            assertEquals(i + 1, a.wins());
            assertEquals(i < 2, a.protect());
            if (i < 2) {
                a.deposit(dir, "GOLD_INGOT", 1);
                a = Encounter.load(a.file(dir), Map.of(p.id(), p));
                assertEquals(1, a.take("GOLD_INGOT", 64));
                a.deposit(dir, "GOLD_INGOT", 1);
                a.deposit(dir, "DIAMOND", 1);
                assertEquals(Phase.WAITING, a.round.phase);
                assertEquals(0, a.take("DIAMOND", 10));
            }
        }
        assertFalse(a.canRecall());
        assertFalse(a.sealed(a.center.plus(new Point(3, 0, 0))));
    }

    @Test
    void failedWriteAndRepeatedPayment() throws Exception {
        var a = new Encounter(UUID.randomUUID(), new Point(0, 70, 0), profile());
        a.round.reset(true);
        a.deposit(dir, "GOLD_INGOT", 2);
        assertThrows(
                java.io.IOException.class, () -> a.deposit(dir.resolve("absent"), "DIAMOND", 1));
        assertEquals(0, a.used());
        assertEquals(0, a.take("GOLD_INGOT", 1));
        assertEquals(1, a.take("DIAMOND", 1));
        a.deposit(dir, "DIAMOND", 1);
        assertEquals(1, a.used());
        assertThrows(IllegalArgumentException.class, () -> a.deposit(dir, "DIAMOND", 1));
        assertNotEquals(
                a.draw("test", a.cfg.rules().recalls()), a.draw("test", a.cfg.rules().recalls()));
    }

    @Test
    void safeProfiles() {
        assertThrows(
                IllegalArgumentException.class,
                () -> Profile.read("bad", Map.of("skin-file", "../x")));
        assertThrows(
                IllegalArgumentException.class,
                () -> Profile.read("bad", Map.of("costs", Map.of("AIR", 1))));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        Profile.read(
                                "bad",
                                Map.of(
                                        "max-revivals",
                                        -1,
                                        "core",
                                        List.of("1 0 2"),
                                        "unlock-after",
                                        List.of(1))));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        Profile.read(
                                "bad",
                                Map.of(
                                        "core",
                                        List.of("1 0 0", "0 0 1"),
                                        "max-revivals",
                                        2,
                                        "unlock-after",
                                        List.of(1, 2))));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        Profile.read(
                                "bad",
                                Map.of(
                                        "bonus-drops",
                                        List.of(Map.of("item", "DIAMOND", "chance", 1.2)))));
    }

    @Test
    void shapesAndLimits() {
        assertTrue(Rules.hits(Rules.Skill.CROSS, 1, 8, 10));
        assertFalse(Rules.hits(Rules.Skill.CROSS, 2, 8, 10));
        assertTrue(Rules.hits(Rules.Skill.RING, 4, 0, 10));
        assertFalse(Rules.hits(Rules.Skill.RING, 9, 0, 10));
        assertFalse(Rules.hits(Rules.Skill.GATHER, 4, 0, 10));
        assertTrue(Rules.hits(Rules.Skill.GATHER, 5, 0, 10));
        assertEquals(1024, Rules.scale(80, 32, Long.MAX_VALUE, 1024));
        assertEquals(2, Rules.stage(75, 100));
        assertEquals(4, Rules.stage(25, 100));
    }
}
