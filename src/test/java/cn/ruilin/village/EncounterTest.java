package cn.ruilin.village;

import static cn.ruilin.village.Encounter.*;
import static cn.ruilin.village.Encounter.Phase.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

class EncounterTest {
    @TempDir Path dir;
    final UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();

    @Test
    void publicStartsOnlyAfterConsentAndCountdown() {
        Round r = new Round(Mode.PUBLIC, false);
        r.tick(1000, true, 0, 30);
        assertEquals(WAITING, r.phase);
        assertFalse(r.allowed(alice));
        assertFalse(r.allowed(bob));
        assertTrue(r.confirm(alice, 0, 5));
        assertFalse(r.confirm(bob, 0, 5));
        r.tick(99, true, 3000, 30);
        assertFalse(r.allowed(bob));
        r.tick(1, true, 5000, 30);
        assertTrue(r.allowed(alice));
        assertTrue(r.allowed(bob));
    }

    @Test
    void soloAndStaleInvites() {
        Round r = new Round(Mode.SOLO, false);
        assertTrue(r.confirm(alice, 0, 1));
        assertFalse(r.confirm(bob, 0, 1));
        r.tick(20, true, 0, 30);
        assertTrue(r.allowed(alice));
        assertFalse(r.allowed(bob));
        r.reset(true);
        assertFalse(r.allowed(alice));
        assertFalse(r.confirm(alice, r.epoch, 1));
        r.reset(false);
        assertFalse(r.confirm(alice, 0, 1));
        assertTrue(r.confirm(bob, r.epoch, 1));
    }

    @Test
    void optInAndRecovery() {
        Round r = new Round(Mode.JOIN, false);
        assertTrue(r.confirm(alice, 0, 5));
        r.tick(100, true, 0, 30);
        assertFalse(r.allowed(bob));
        assertTrue(r.confirm(bob, 0, 5));
        assertTrue(r.allowed(bob));
        assertFalse(r.confirm(bob, 0, 5));
        r.tick(5, false, 5000, 30);
        r.tick(5, false, 34999, 30);
        assertEquals(ACTIVE, r.phase);
        r.tick(5, true, 35000, 30);
        r.tick(5, false, 40000, 30);
        r.tick(5, false, 69999, 30);
        assertEquals(ACTIVE, r.phase);
        r.tick(5, false, 70000, 30);
        assertEquals(WAITING, r.phase);
        assertTrue(r.party.isEmpty());
        assertFalse(r.confirm(bob, 0, 5));
    }

    @Test
    void soloRaceOnlyOneStarter() throws Exception {
        var r = new Round(Mode.SOLO, false);
        var ready = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a =
                    pool.submit(
                            () -> {
                                ready.await();
                                return r.confirm(alice, 0, 5);
                            });
            var b =
                    pool.submit(
                            () -> {
                                ready.await();
                                return r.confirm(bob, 0, 5);
                            });
            ready.countDown();
            assertNotEquals(a.get(), b.get());
            assertEquals(1, r.party.size());
        }
    }

    @Test
    void saveLoadAndCoreBoundary() throws Exception {
        var cfg = Profile.read("keeper", Map.of("core", List.of("1 0 -2")));
        UUID world = UUID.randomUUID();
        Encounter a = new Encounter(world, new Point(-17, 65, -20), cfg);
        assertTrue(a.contains(-27, 62, -30));
        assertTrue(a.contains(-7, 73, -10));
        assertFalse(a.contains(-6, 65, -20));
        assertTrue(a.overlaps(new Encounter(world, new Point(3, 65, -20), cfg)));
        assertFalse(a.overlaps(new Encounter(world, new Point(4, 65, -20), cfg)));
        assertFalse(a.overlaps(new Encounter(alice, a.center, cfg)));
        a.round.confirm(alice, 0, 5);
        a.round.tick(100, true, 0, 30);
        a.save(dir, false);
        var profiles = Map.of(cfg.id(), cfg);
        var restored = Encounter.load(a.file(dir), profiles);
        assertEquals(WAITING, restored.round.phase);
        assertTrue(restored.locked());
        assertTrue(restored.round.party.isEmpty());
        assertTrue(restored.core.contains(new Point(-16, 65, -22)));
        restored.save(dir, true);
        var cleared = Encounter.load(a.file(dir), profiles);
        assertFalse(cleared.locked());
        assertFalse(cleared.round.confirm(alice, 0, 5));
        cleared.save(dir, false);
        assertTrue(Encounter.load(a.file(dir), profiles).locked());
    }

    @Test
    void rejectUnsafeConfiguration() {
        assertThrows(
                IllegalArgumentException.class,
                () -> Profile.read("a", Map.of("core", List.of("50 1 1"))));
        assertThrows(IllegalArgumentException.class, () -> Profile.read("a", Map.of("amount", 0)));
        assertThrows(
                IllegalArgumentException.class, () -> Profile.read("a", Map.of("radius", 200)));
        assertThrows(
                IllegalArgumentException.class,
                () -> Profile.read("a", Map.of("appearance", "PLAYER")));
    }

    @Test
    void validateListenerSignaturesAgainstPaper() throws Exception {
        int handlers = 0;
        for (Class<?> type : List.of(ChallengeService.class, ArenaGuard.class)) {
            for (var method : type.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(org.bukkit.event.EventHandler.class)) continue;
                assertEquals(1, method.getParameterCount());
                Class<?> event = method.getParameterTypes()[0];
                assertTrue(org.bukkit.event.Event.class.isAssignableFrom(event));
                var list = event.getMethod("getHandlerList");
                assertTrue(
                        java.lang.reflect.Modifier.isStatic(list.getModifiers()), event.toString());
                handlers++;
            }
        }
        assertTrue(handlers > 30);
    }
}
