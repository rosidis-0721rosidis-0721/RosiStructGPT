package cn.ruilin.village;

import static cn.ruilin.village.Nbt.*;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

class NativePackTest {
    @TempDir Path home;
    Composer composer;
    Path pack, data;

    void json(String path, String content) throws Exception {
        Path file = data.resolve(path + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @BeforeEach
    void init() throws Exception {
        composer = new Composer(home, VillageBootstrap::parse, getClass().getClassLoader());
        pack = home.resolve("packs/input");
        data = pack.resolve("data/unit");
        Files.createDirectories(data.resolve("structure"));
        Files.writeString(
                pack.resolve("pack.yml"),
                """
                format: 2
                id: unit:test
                version: '1.0.0'
                authors: [Test]
                license: MIT
                structures:
                  input:
                    section: nether
                    encounter:
                      id: actor
                      profile:
                        costs: {GOLD_INGOT: 3}
                        skills: [CROSS]
                """);
        json(
                "worldgen/structure/input",
                """
{"type":"minecraft:jigsaw","biomes":["minecraft:nether_wastes"],"start_pool":"unit:root","size":1,"max_distance_from_center":40,"start_height":{"absolute":32},"step":"surface_structures","spawn_overrides":{},"use_expansion_hack":false}
""");
        json(
                "worldgen/structure_set/input",
                """
{"structures":[{"structure":"unit:input","weight":1}],"placement":{"type":"minecraft:random_spread","salt":43218,"spacing":32,"separation":12}}
""");
        json(
                "worldgen/template_pool/root",
                """
{"fallback":"minecraft:empty","elements":[{"weight":1,"element":{"element_type":"minecraft:single_pool_element","processors":"minecraft:empty","projection":"rigid","location":"unit:sample"}}]}
""");
        // An in-memory codec fixture only. No building or binary fixture is stored in the project.
        var blocks = new Seq(10);
        var palette = new Seq(10);
        var entities = new Seq(10);
        palette.add(tag("Name", "minecraft:air"));
        blocks.add(tag("pos", PackTest.ints(0, 0, 0), "state", 0));
        var tags = new Seq(8);
        tags.add("rosistructgpt.arena.unit:actor");
        var pos = new Seq(6);
        pos.addAll(List.of(.5d, 0d, .5d));
        entities.add(
                tag(
                        "blockPos",
                        PackTest.ints(0, 0, 0),
                        "pos",
                        pos,
                        "nbt",
                        tag("id", "minecraft:marker", "Tags", tags, "CustomName", "drop")));
        Files.write(
                data.resolve("structure/sample.nbt"),
                encode(
                        tag(
                                "size",
                                PackTest.ints(1, 1, 1),
                                "DataVersion",
                                4671,
                                "blocks",
                                blocks,
                                "entities",
                                entities,
                                "palette",
                                palette)));
    }

    @Test
    void loadAndRestore() throws Exception {
        var batch = composer.generate().content();
        assertFalse(batch.recovered, batch.reports.toString());
        assertTrue(batch.profiles.containsKey("unit:actor"));
        assertTrue(batch.journal().contains("encounter:unit:actor"));
        var marker =
                (Tag)
                        decode(batch.resources.get("data/unit/structure/sample.nbt"))
                                .list("entities")
                                .getFirst();
        assertEquals(Set.of("id", "Tags"), marker.tag("nbt").keySet());
        batch.commit();
        Files.delete(data.resolve("structure/sample.nbt"));
        var restored = composer.generate().content();
        assertTrue(restored.recovered);
        assertTrue(restored.pages.containsKey("unit:input"));
    }

    @Test
    void rejectsDamage() throws Exception {
        json("worldgen/structure/input", "{broken");
        var result = composer.generate().content();
        assertTrue(result.recovered);
        assertTrue(result.resources.isEmpty());
    }

    @Test
    void requiresPlacement() throws Exception {
        Files.delete(data.resolve("worldgen/structure_set/input.json"));
        var result = composer.generate().content();
        assertTrue(result.recovered);
        assertTrue(result.resources.isEmpty());
    }

    @Test
    void wrongDimension() throws Exception {
        var f = pack.resolve("pack.yml");
        Files.writeString(f, Files.readString(f).replace("section: nether", "section: end"));
        var result = composer.generate().content();
        assertTrue(result.recovered);
        assertTrue(result.pages.isEmpty());
    }

    @Test
    void zip() throws Exception {
        Path out = pack.resolveSibling("input.zip");
        try (var file = new ZipOutputStream(Files.newOutputStream(out));
                var paths = Files.walk(pack)) {
            for (var item : paths.filter(Files::isRegularFile).toList()) {
                file.putNextEntry(
                        new ZipEntry(pack.relativize(item).toString().replace('\\', '/')));
                Files.copy(item, file);
                file.closeEntry();
            }
        }
        Files.move(pack, home.resolve("stored"));
        var result = composer.generate().content();
        assertFalse(result.recovered, result.reports.toString());
        assertEquals(4, result.resources.size());
    }
}
