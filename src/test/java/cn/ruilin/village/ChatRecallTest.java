package cn.ruilin.village;

import static cn.ruilin.village.Encounter.*;

import static org.junit.jupiter.api.Assertions.*;

import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

class ChatRecallTest {
    @TempDir Path dir;
    final UUID w = UUID.randomUUID(),
            alice = UUID.randomUUID(),
            bob = UUID.randomUUID(),
            actor = UUID.randomUUID();
    final Point center = new Point(10, 64, -10);

    Encounter site(Mode mode, int cap) {
        return new Encounter(
                w, center, Profile.read("test", Map.of("mode", mode.name(), "max-revivals", cap)));
    }

    Encounter reload(Encounter e) throws Exception {
        return Encounter.load(e.file(dir), Map.of("test", e.cfg));
    }

    @Test
    void optionalEncounterLines() {
        var blank = site(Mode.JOIN, 0);
        assertEquals("", blank.chooseLine(true));
        assertEquals("", blank.chooseLine(false));
        var a =
                new Encounter(
                        w,
                        center,
                        Profile.read(
                                "test",
                                Map.of(
                                        "start-lines",
                                        List.of("A", "B", "A"),
                                        "defeat-lines",
                                        "C")));
        String last = a.chooseLine(false);
        for (int n = 0; n < 10; n++) {
            String current = a.chooseLine(false);
            assertNotEquals(last, current);
            assertEquals("C", a.chooseLine(true));
            last = current;
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> Profile.read("test", Map.of("start-lines", List.of(""))));
    }

    @Test
    void namedDeath() {
        var message = ChallengeService.defeatMessage("User", "Example");
        assertEquals(
                "Example",
                ((net.kyori.adventure.text.TextComponent) message.children().get(1)).content());
    }

    @Test
    void audienceBoundedByPlayerWorldAndBuilding() {
        for (var mode : Mode.values()) {
            var a = site(mode, 1);
            assertTrue(a.hears(alice, alice, w, center));
            assertEquals(mode != Mode.SOLO, a.hears(alice, bob, w, center));
            assertFalse(a.hears(alice, alice, UUID.randomUUID(), center));
            assertFalse(a.hears(alice, alice, w, new Point(21, 64, -10)));
            assertFalse(a.hears(alice, bob, w, new Point(10, 73, -10)));
        }
    }

    @Test
    void clickableChatAndExpiredOrMisdirectedOptions() {
        var a = site(Mode.SOLO, 1);
        var option = Prompt.issue(alice, a, actor, 1000);
        String token = option.code().toString();
        var component = ChallengeService.choice("接受", "accept", option, NamedTextColor.GREEN);
        assertEquals(ClickEvent.Action.RUN_COMMAND, component.clickEvent().action());
        assertEquals("/rschallenge accept " + token, component.clickEvent().value());
        assertTrue(option.valid(token, alice, a, actor, 30999));
        assertFalse(option.valid(token, bob, a, actor, 1001));
        assertFalse(option.valid(token, alice, a, actor, 31000));
        assertFalse(option.valid(token, alice, site(Mode.SOLO, 1), actor, 1001));
        assertFalse(option.valid(token, alice, a, UUID.randomUUID(), 1001));
        assertFalse(option.valid("old", alice, a, actor, 1001));
        a.round.reset(false);
        assertFalse(option.valid(token, alice, a, actor, 1002));
    }

    @Test
    void noRecallAndUnlimitedRecall() throws Exception {
        var never = site(Mode.SOLO, 0);
        never.round.reset(true);
        assertFalse(never.recordRecall(dir));
        assertFalse(ChallengeService.recallHint(never).contains("/rschallenge"));
        assertEquals(0, never.used());
        assertFalse(never.locked());
        var unlimited = site(Mode.JOIN, -1);
        for (int i = 1; i <= 12; i++) {
            unlimited.round.reset(true);
            assertTrue(unlimited.recordRecall(dir));
            assertEquals(i, unlimited.used());
            assertEquals(-1, unlimited.remaining());
            assertFalse(unlimited.recordRecall(dir));
        }
        assertEquals(12, reload(unlimited).used());
    }

    @Test
    void countPerBuildingAndRespectLimitAfterRestart() throws Exception {
        Encounter a = site(Mode.PUBLIC, 2), b = new Encounter(w, new Point(200, 64, 10), a.cfg);
        assertFalse(a.recordRecall(dir));
        a.round.reset(true);
        a.save(dir, true);
        b.round.reset(true);
        b.save(dir, true);
        assertTrue(a.recordRecall(dir));
        a = reload(a);
        assertTrue(a.locked());
        assertEquals(1, a.used());
        assertEquals(1, a.remaining());
        a.round.reset(false);
        assertFalse(a.recordRecall(dir));
        assertEquals(1, a.used());
        a.round.reset(true);
        assertTrue(a.recordRecall(dir));
        a.round.reset(true);
        a.save(dir, true);
        assertEquals(0, reload(a).remaining());
        assertFalse(reload(a).recordRecall(dir));
        assertTrue(reload(b).canRecall());
        assertEquals(2, reload(b).remaining());
    }

    @Test
    void overridePersistsAndDoesNotResetCount() throws Exception {
        var a = site(Mode.JOIN, 1);
        a.round.reset(true);
        assertTrue(a.recordRecall(dir));
        a.round.reset(true);
        a.setLimit(dir, 3);
        a = reload(a);
        assertEquals(2, a.remaining());
        a.setLimit(dir, 0);
        assertFalse(a.canRecall());
        a.setLimit(dir, -1);
        assertTrue(reload(a).canRecall());
        a.setLimit(dir, null);
        assertFalse(reload(a).canRecall());
        assertEquals(1, a.used());
    }

    @Test
    void failedWriteDoesNotUseQuotaOrChangeLock() throws Exception {
        var a = site(Mode.SOLO, 2);
        a.round.reset(true);
        assertThrows(IOException.class, () -> a.recordRecall(dir.resolve("missing")));
        assertTrue(a.canRecall());
        assertEquals(0, a.used());
        assertEquals(2, a.remaining());
        assertThrows(IOException.class, () -> a.setLimit(dir.resolve("missing"), 0));
        assertEquals(2, a.limit());
    }

    @Test
    void competingRecallsConsumeOneSlot() throws Exception {
        var a = site(Mode.PUBLIC, 3);
        a.round.reset(true);
        try (var exec = Executors.newFixedThreadPool(2)) {
            var first = exec.submit(() -> a.recordRecall(dir));
            var second = exec.submit(() -> a.recordRecall(dir));
            assertNotEquals(first.get(), second.get());
        }
        assertEquals(1, reload(a).used());
    }
}
