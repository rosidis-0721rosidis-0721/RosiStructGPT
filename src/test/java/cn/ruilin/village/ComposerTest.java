package cn.ruilin.village;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

final class ComposerTest {
    @TempDir Path work;

    private Composer composer() {
        // Supply a synthetic empty pool element. Nothing here depends on a saved build.
        ClassLoader server =
                new ClassLoader(null) {
                    @Override
                    public InputStream getResourceAsStream(String name) {
                        assertEquals(Composer.POOL, name);
                        String pool =
                                """
{"elements":[{"element":{"element_type":"minecraft:empty_pool_element"},"weight":1}],
 "fallback":"minecraft:empty"}
""";
                        return new ByteArrayInputStream(pool.getBytes(StandardCharsets.UTF_8));
                    }
                };
        return new Composer(work.resolve("rosidis"), VillageBootstrap::parse, server);
    }

    @Test
    void firstStartNeedsNeitherTemplatesNorCraftEngine() throws Exception {
        var first = composer().generate();
        assertFalse(first.hasData());
        assertTrue(first.journal().isEmpty());
        assertFalse(first.craftEngine());
        assertTrue(first.used().isEmpty());
        assertTrue(first.summary().isEmpty());
        for (String folder : List.of("buildings", "packs")) {
            try (var entries = Files.list(first.file().getParent().resolve(folder))) {
                assertEquals(0, entries.count());
            }
        }
        try (var zip = new ZipFile(first.file().toFile())) {
            assertEquals(1, zip.size());
            assertNotNull(zip.getEntry("pack.mcmeta"));
        }
    }

    private static Nbt.Seq list(int type, Object... values) {
        var list = new Nbt.Seq(type);
        list.addAll(List.of(values));
        return list;
    }

    private static byte[] singleCell(String name) throws IOException {
        var entry = Nbt.tag("pos", list(3, 0, 0, 0), "state", 0);
        return Nbt.encode(
                Nbt.tag(
                        "DataVersion",
                        4671,
                        "size",
                        list(3, 1, 1, 1),
                        "palette",
                        list(10, Nbt.tag("Name", name)),
                        "blocks",
                        list(10, entry),
                        "entities",
                        list(10)));
    }

    @Test
    void vanillaImportPreservesThePoolAndLastGoodOutput() throws Exception {
        var composer = composer();
        composer.init();
        Path dir = Files.createDirectory(work.resolve("rosidis/buildings/probe"));
        Path config = dir.resolve("building.yml");
        byte[] cell = singleCell("minecraft:air");
        Files.write(dir.resolve("house.nbt"), cell);
        Files.writeString(
                config,
                """
                enabled: true
                weight: 2
                independent: true
                entrance: "0 0 0 north"
                chest-loot: false
                """);
        var output = composer.generate();
        assertTrue(output.hasData());
        assertTrue(output.usesVillagePool());
        assertEquals("ruilin:plains_probe", output.journal().get("house:probe").get("key"));
        assertThrows(UnsupportedOperationException.class, () -> output.journal().clear());
        assertArrayEquals(cell, Files.readAllBytes(dir.resolve("house.nbt")));
        try (var zip = new ZipFile(output.file().toFile())) {
            String data =
                    new String(
                            zip.getInputStream(zip.getEntry(Composer.POOL)).readAllBytes(),
                            StandardCharsets.UTF_8);
            assertEquals(2, ((List<?>) VillageBootstrap.parse(data).get("elements")).size());
            assertTrue(data.contains("ruilin:village/plains/probe"));
            assertNotNull(zip.getEntry("data/ruilin/worldgen/structure_set/plains_probe.json"));
            assertNotNull(zip.getEntry("data/ruilin/worldgen/structure/plains_probe.json"));
        }
        byte[] previous = Files.readAllBytes(output.file());
        Files.writeString(config, Files.readString(config).replace("weight: 2", "weight: 0"));
        assertThrows(IOException.class, composer::generate);
        assertArrayEquals(previous, Files.readAllBytes(output.file()));
    }

    @Test
    void enabledModulesCanSupplyExternalResourcesWithoutEditingVillagePools() throws Exception {
        var composer = composer();
        composer.init();
        String resource = "data/demo/tags/worldgen/biome/allowed.json";
        Path file = work.resolve("rosidis/packs/first").resolve(resource);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"values\":[\"minecraft:plains\"]}");
        var output = composer.generate();
        assertTrue(output.hasData());
        assertFalse(output.usesVillagePool());
        try (var zip = new ZipFile(output.file().toFile())) {
            assertNull(zip.getEntry(Composer.POOL));
            assertArrayEquals(
                    Files.readAllBytes(file),
                    zip.getInputStream(zip.getEntry(resource)).readAllBytes());
        }
        Path duplicate = work.resolve("rosidis/packs/second").resolve(resource);
        Files.createDirectories(duplicate.getParent());
        Files.copy(file, duplicate);
        assertThrows(java.util.zip.ZipException.class, composer::generate);
        Files.writeString(
                work.resolve("rosidis/config.yml"), "enabled: false\ncraftengine: false\n");
        assertFalse(composer.generate().hasData());
    }

    @Test
    void remapsCustomBlockNumbers() throws Exception {
        var data = Nbt.decode(singleCell("craftengine:custom_7"));
        data.put("size", list(3, 2, 1, 1));
        data.list("palette").add(Nbt.tag("Name", "minecraft:air"));
        data.list("blocks").add(Nbt.tag("pos", list(3, 1, 0, 0), "state", 1));
        var result =
                House.convert(
                        Nbt.encode(data),
                        "1 0 0 east",
                        null,
                        false,
                        Map.of(7, "demo:state"),
                        Map.of("demo:state", 14));
        assertEquals(1, result.custom());
        var first = (Nbt.Tag) Nbt.decode(result.bytes()).list("palette").getFirst();
        assertEquals("craftengine:custom_14", first.str("Name"));
    }

    @Test
    void rejectsBannerPatternDrops() {
        var cfg =
                Map.<String, Object>of(
                        "rolls",
                        List.of(1, 2),
                        "items",
                        List.of("minecraft:flow_banner_pattern 1 1 1"));
        assertThrows(
                IllegalArgumentException.class, () -> Composer.loot(cfg, "ruilin:chests/check"));
    }

    @Test
    void publicMetadataIsAllowlistedAndOptOutIsLocal() {
        var index = new JournalIndex();
        index.house("x", Map.of("codex", false), true, true, 1);
        assertTrue(index.snapshot().isEmpty());
        index.house("y", Map.of("codex-name", "Y", "unrelated", "omit"), false, true, 1);
        var row = index.snapshot().get("house:y");
        assertFalse(row.containsKey("key"));
        assertFalse(row.containsValue("omit"));
        assertEquals("Y", row.get("name"));
        index.module(
                "data/test/worldgen/structure/set/id.json",
                new byte[0],
                text -> Map.of("biomes", "#minecraft:is_end"));
        assertEquals("end", index.snapshot().get("test:set/id").get("section"));
    }
}
