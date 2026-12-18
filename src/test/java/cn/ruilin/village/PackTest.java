package cn.ruilin.village;

import static cn.ruilin.village.Nbt.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

class PackTest {
    @TempDir Path tmp;
    Path home, pack, manifest;
    Composer composer;
    String doc =
            """
            format: 1
            id: check:unit
            authors: [Test]
            version: '1.0.0'
            license: MIT
            structures:
              entry:
                template: templates/unit.nbt
                spacing: 40
                separation: 15
                biomes: ['minecraft:plains']
                boss:
                  id: actor
                  at: [0, 1, 0]
                  profile: {name: Actor, health: 60, start-lines: ['A','B']}
                journal: {icon: MAP}
            """;

    static Seq ints(int... nums) {
        Seq s = new Seq(3);
        for (int n : nums) s.add(n);
        return s;
    }

    // One support block and three air cells exercise the marker validator.
    @BeforeEach
    void setup() throws Exception {
        home = tmp.resolve("rosidis");
        pack = home.resolve("packs/unit");
        Files.createDirectories(pack.resolve("templates"));
        manifest = Files.writeString(pack.resolve("pack.yml"), doc);
        var blocks = new Seq(10);
        var states = new Seq(10);
        states.add(tag("Name", "minecraft:stone"));
        states.add(tag("Name", "minecraft:air"));
        for (int i = 0; i < 4; i++) blocks.add(tag("pos", ints(0, i, 0), "state", Math.min(i, 1)));
        Files.write(
                pack.resolve("templates/unit.nbt"),
                encode(
                        tag(
                                "DataVersion",
                                4671,
                                "size",
                                ints(1, 4, 1),
                                "palette",
                                states,
                                "blocks",
                                blocks,
                                "entities",
                                new Seq(10))));
        composer = new Composer(home, VillageBootstrap::parse, getClass().getClassLoader());
    }

    ContentPacks read() throws Exception {
        var result = composer.generate();
        var batch = result.content();
        assertFalse(batch.recovered, batch.reports.toString());
        assertTrue(result.hasData());
        assertFalse(result.usesVillagePool());
        assertFalse(result.craftEngine());
        return batch;
    }

    @Test
    void keepsVersionsAndSettings() throws Exception {
        var file = Files.createDirectories(home.resolve("overrides")).resolve("check.unit.yml");
        Files.writeString(file, "structures: {entry: {spacing: 80}}");
        var a = read();
        a.commit();
        a.releaseBinaries();
        assertTrue(a.journal().contains("check:actor"));
        assertTrue(a.profiles.containsKey("check:actor"));
        assertEquals("1.0.0", a.sources.get("check:unit").version());
        Files.writeString(manifest, doc.replace("1.0.0", "2.0.0"));
        var b = read();
        b.commit();
        assertTrue(Files.exists(home.resolve("pack-state/previous.zip")));
        assertTrue(Files.readString(manifest).contains("spacing: 40"));
        assertTrue(
                new String(b.resources.get("data/check/worldgen/structure_set/entry.json"))
                        .contains("\"spacing\":80"));
        Files.writeString(manifest, doc);
        var reverted = composer.generate().content();
        assertTrue(reverted.recovered);
        assertEquals("2.0.0", reverted.sources.get("check:unit").version());
    }

    @Test
    void validation() throws Exception {
        var good = read();
        good.commit();
        for (String bad :
                List.of(
                        doc.replace("format: 1", "format: 2"),
                        doc.replace("plains", "does_not_exist"),
                        doc.replace("templates/unit.nbt", "../unit.nbt"),
                        doc.replace("actor", "entry"),
                        doc.replace("[0, 1, 0]", "[0, 2, 0]"),
                        doc + "requires: {packs: {'check:missing': '1.0.0'}}",
                        doc + "requires: {packs: {'check:unit': '1.0.0'}}")) {
            Files.writeString(manifest, bad);
            assertTrue(composer.generate().content().recovered, bad);
        }
    }

    @Test
    void zipAndDirectory() throws Exception {
        var a = read();
        a.commit();
        Path file = home.resolve("packs/check.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var e : a.sources.get("check:unit").files().entrySet())
                Composer.put(zip, e.getKey(), e.getValue());
        }
        assertTrue(composer.generate().content().recovered);
        Files.move(pack, tmp.resolve("old"));
        Path legacy =
                Files.createDirectories(home.resolve("packs/old/data/test/worldgen/structure"));
        Files.writeString(legacy.resolve("other.json"), "{\"biomes\":\"#minecraft:is_end\"}");
        var output = composer.generate();
        assertFalse(output.content().recovered);
        assertTrue(output.journal().containsKey("test:other"));
        assertTrue(output.content().pages.containsKey("check:entry"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            Composer.put(zip, "../outside", "bad");
        }
        assertTrue(composer.generate().content().recovered);
        assertFalse(Files.exists(home.resolve("outside")));
    }

    @Test
    void savedProfileMustSurvive() throws Exception {
        var batch = read();
        batch.commit();
        var profile = Encounter.Profile.read("check:actor", batch.profiles.get("check:actor"));
        var a = new Encounter(UUID.randomUUID(), new Encounter.Point(1, 1, 1), profile);
        a.save(Files.createDirectories(home.resolve("encounters/sites")), true);
        Files.move(pack, tmp.resolve("old"));
        assertTrue(composer.generate().content().recovered);
    }
}
