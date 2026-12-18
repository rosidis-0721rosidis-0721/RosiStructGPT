package cn.ruilin.village;

import static cn.ruilin.village.Nbt.require;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Runs once per startup. No chunk, world or entity API calls. */
final class Composer {
    static final String PLUGIN_NAME = "RosiStructGPT";
    private static final String CONFIG_FOLDER = "rosidis";
    private static final List<String> LEGACY_FOLDERS = List.of("RuilinVillages", PLUGIN_NAME);
    static final String POOL = "data/minecraft/worldgen/template_pool/village/plains/houses.json";
    static final String BASE = "data/ruilin/";
    static final String META =
            """
{"pack":{"pack_format":94,"min_format":[94,1],"max_format":[94,1],"description":"RosiStructGPT 1.9.1 | Minecraft Java 1.21.11"}}
""";
    private static final String HOUSE =
            """
{"element":{"element_type":"minecraft:single_pool_element","location":"ruilin:village/plains/%s","processors":"minecraft:empty","projection":"rigid"},"weight":%d}\
""";

    @FunctionalInterface
    interface Reader {
        Map<String, Object> load(String text) throws Exception;
    }

    record Output(
            Path file,
            List<String> summary,
            Map<String, Integer> used,
            boolean usesVillagePool,
            boolean craftEngine,
            boolean hasData,
            Map<String, Map<String, String>> journal,
            ContentPacks content) {}

    private final Reader reader;
    private final ClassLoader serverResources;
    private final Path home, buildings, packs, cache;

    Composer(Path dir, Reader reader, ClassLoader serverResources) {
        home = dir.toAbsolutePath().normalize();
        this.reader = reader;
        this.serverResources = serverResources;
        buildings = home.resolve("buildings");
        packs = home.resolve("packs");
        cache = home.resolveSibling("CraftEngine").resolve("cache/custom_block_states.json");
    }

    static Path configurationDirectory(Path pluginDirectory) {
        Path current = pluginDirectory.toAbsolutePath().normalize().resolveSibling(CONFIG_FOLDER);
        if (!hasConfiguration(current)) {
            for (String old : LEGACY_FOLDERS) {
                Path legacy = current.resolveSibling(old);
                require(!hasConfiguration(legacy), "请先把配置目录 " + legacy + " 改名为 " + CONFIG_FOLDER);
            }
        }
        return current;
    }

    private static boolean hasConfiguration(Path dir) {
        return Files.exists(dir.resolve("config.yml"), LinkOption.NOFOLLOW_LINKS)
                || Files.exists(dir.resolve("buildings"), LinkOption.NOFOLLOW_LINKS)
                || Files.exists(dir.resolve(".installed"), LinkOption.NOFOLLOW_LINKS);
    }

    private String vanillaPool() throws IOException {
        try (InputStream input = serverResources.getResourceAsStream(POOL)) {
            if (input != null) return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        // Some loaders isolate the server's built-in data from plugins.
        Path fallback = home.resolve("base/houses.json");
        require(Files.isRegularFile(fallback), "请从 1.21.11 原版 JAR 提取 " + POOL + " 到 " + fallback);
        return new String(bytes(fallback, 1024 * 1024), StandardCharsets.UTF_8);
    }

    static byte[] bytes(Path p, int max) throws IOException {
        require(Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS), "找不到常规文件 " + p);
        require(Files.size(p) <= max, "文件过大 " + p);
        return Files.readAllBytes(p);
    }

    private Map<String, Object> load(Path p) throws Exception {
        try {
            return reader.load(new String(bytes(p, 8 * 1024 * 1024), StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IOException(p.getFileName() + " 读取失败，" + ex.getMessage(), ex);
        }
    }

    void init() throws IOException {
        for (Path folder : List.of(buildings, packs)) {
            Files.createDirectories(folder);
            require(!Files.isSymbolicLink(folder), "请使用实际目录 " + folder);
        }
        Path config = home.resolve("config.yml");
        if (!Files.exists(config, LinkOption.NOFOLLOW_LINKS)) {
            try (InputStream input = Composer.class.getResourceAsStream("/initial/config.yml")) {
                Files.copy(Objects.requireNonNull(input), config);
            }
        }
    }

    static boolean flag(Map<String, Object> c, String key) {
        require(c.get(key) instanceof Boolean, key + " 必须为 true 或 false");
        return (Boolean) c.get(key);
    }

    private static boolean optionalFlag(Map<String, Object> cfg, String key, boolean fallback) {
        return cfg.containsKey(key) ? flag(cfg, key) : fallback;
    }

    static int integer(Object value, int lo, int hi, String key) {
        require(
                value instanceof Integer i && i >= lo && i <= hi,
                key + " 应为 " + lo + "～" + hi + " 的整数");
        return (Integer) value;
    }

    static Map<String, Integer> states(Map<String, Object> data) {
        Map<String, Integer> result = new LinkedHashMap<>();
        Set<Integer> occupied = new HashSet<>();
        for (var pair : data.entrySet()) {
            int n = integer(pair.getValue(), 0, 1000000, "CE ID");
            require(occupied.add(n), "CE 内部编号重复 " + n);
            result.put(pair.getKey(), n);
        }
        return result;
    }

    private static Map<Integer, String> invert(Map<String, Integer> map) {
        Map<Integer, String> inv = new HashMap<>();
        map.forEach((k, v) -> inv.put(v, k));
        return inv;
    }

    Map<String, Integer> current() throws Exception {
        require(
                Files.isRegularFile(cache),
                "找不到 CraftEngine/cache/custom_block_states.json，请先确认 CE 已成功启动过");
        return states(load(cache));
    }

    private static String entries(Object value) {
        require(
                value instanceof List<?> items && !items.isEmpty() && items.size() <= 128,
                "物品列表需要 1～128 项");
        var parts = new StringJoiner(",\n");
        for (Object row : (List<?>) value) {
            String[] a = row.toString().trim().split("\\s+");
            require(
                    a.length == 4 && a[0].matches("[a-z0-9_.-]+:[a-z0-9_./-]+"),
                    "物品格式应为 ID 权重 最少数量 最多数量，收到 " + row);
            String material = a[0].substring(a[0].indexOf(':') + 1);
            require(
                    !material.equals("banner_pattern") && !material.endsWith("_banner_pattern"),
                    "结构战利品不允许旗帜图案物品 " + a[0]);
            int weight = integer(Integer.valueOf(a[1]), 1, 10000, "物品权重");
            int min = integer(Integer.valueOf(a[2]), 1, 64, "最少数量");
            int max = integer(Integer.valueOf(a[3]), min, 64, "最多数量");
            String type = a[0].startsWith("minecraft:") ? "minecraft:item" : "craftengine:item";
            String count =
                    max == 1
                            ? ""
                            : """
,"functions":[{"function":"minecraft:set_count","count":{"type":"minecraft:uniform","min":%d,"max":%d}}]\
"""
                                    .formatted(min, max);
            parts.add(
                    """
                    {"type":"%s","name":"%s","weight":%d%s}\
                    """
                            .formatted(type, a[0], weight, count));
        }
        return parts.toString();
    }

    static String loot(Map<String, Object> cfg, String lootId) {
        require(cfg.get("rolls") instanceof List<?> l && l.size() == 2, "rolls 需要 [最小, 最大]");
        var rolls = (List<?>) cfg.get("rolls");
        int min = integer(rolls.get(0), 1, 27, "最少抽取次数");
        int max = integer(rolls.get(1), min, 27, "最多抽取次数");
        double chance = ((Number) cfg.getOrDefault("bonus-percent", 0)).doubleValue();
        require(chance >= 0 && chance <= 100, "bonus-percent 必须为 0～100");
        String optional =
                chance == 0
                        ? ""
                        : """
,{"rolls":1,"conditions":[{"condition":"minecraft:random_chance","chance":%s}],"entries":[%s]}\
"""
                                .formatted(
                                        Double.toString(chance / 100), entries(cfg.get("bonus")));
        return """
        {"type":"minecraft:chest","random_sequence":"%s","pools":[
        {"rolls":{"type":"minecraft:uniform","min":%d,"max":%d},"entries":[%s]}%s]}
        """
                .formatted(lootId, min, max, entries(cfg.get("items")), optional);
    }

    static void put(ZipOutputStream zip, String path, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(path);
        entry.setTime(1704067200000L);
        zip.putNextEntry(entry);
        zip.write(bytes);
        zip.closeEntry();
    }

    static void put(ZipOutputStream zip, String path, String text) throws IOException {
        put(zip, path, text.getBytes(StandardCharsets.UTF_8));
    }

    private static List<Path> subdirectories(Path parent) throws IOException {
        try (var files = Files.list(parent)) {
            return files.filter(f -> Files.isDirectory(f, LinkOption.NOFOLLOW_LINKS))
                    .filter(f -> !f.getFileName().toString().startsWith("."))
                    .sorted()
                    .toList();
        }
    }

    // Read only structure-related resources from administrator-supplied directories.
    private int putModules(
            ZipOutputStream zip, List<String> info, JournalIndex index, Set<String> occupied)
            throws IOException {
        int count = 0;
        for (Path module : subdirectories(packs)) {
            if (!PackStore.legacy(module)) continue;
            Path data = module.resolve("data");
            require(Files.isDirectory(data, LinkOption.NOFOLLOW_LINKS), "缺少目录 " + data);
            int before = count;
            try (var walk = Files.walk(data)) {
                for (Path file :
                        walk.filter(f -> Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS))
                                .sorted()
                                .toList()) {
                    String path =
                            module.relativize(file).toString().replace(File.separatorChar, '/');
                    if (file.getFileName().toString().startsWith(".")) continue;
                    require(
                            path.matches(
                                    "data/[a-z0-9_.-]+/(structure/[a-z0-9_./-]+[.]nbt|"
                                        + "(worldgen/(structure|structure_set|template_pool|processor_list)|"
                                        + "tags/worldgen/(biome|structure)|loot_table)/[a-z0-9_./-]+[.]json)"),
                            "不支持的结构资源 " + file);
                    require(!path.equals(POOL), "平原村庄住宅池由 buildings 管理 " + file);
                    byte[] dataBytes = bytes(file, 8 * 1024 * 1024);
                    occupied.add(path);
                    put(zip, path, dataBytes);
                    index.module(path, dataBytes, reader);
                    count++;
                }
            }
            require(count > before, "空结构包 " + module);
            info.add(module.getFileName() + " · 资源文件 / Files " + (count - before));
        }
        return count;
    }

    private static void putIndependent(ZipOutputStream zip, String id, Map<String, Object> settings)
            throws IOException {
        int spacing = integer(settings.getOrDefault("independent-spacing", 72), 12, 4096, "独立生成间距");
        int separation =
                integer(
                        settings.getOrDefault("independent-separation", 40),
                        1,
                        spacing - 1,
                        "独立生成最小间距");
        Object frequency = settings.getOrDefault("independent-frequency", 0.65);
        require(
                frequency instanceof Number n && n.doubleValue() > 0 && n.doubleValue() <= 1,
                "独立生成候选通过率必须大于 0 且不超过 1");
        String structure = "plains_" + id;
        // In 1.21.11 JigsawPlacement only adds the starting piece to the builder at positive depth.
        // House.convert enforces that the sole connector uses minecraft:empty, so depth 1 stays
        // single-piece.
        put(
                zip,
                BASE + "worldgen/structure/" + structure + ".json",
                """
{"type":"minecraft:jigsaw","biomes":["minecraft:plains"],"step":"surface_structures",
 "spawn_overrides":{},"terrain_adaptation":"beard_thin","start_pool":"ruilin:test/%s",
 "size":1,"start_height":{"absolute":-1},"project_start_to_heightmap":"WORLD_SURFACE_WG",
 "max_distance_from_center":32,"use_expansion_hack":false}
"""
                        .formatted(id));
        int salt = (id.hashCode() ^ 0x297E56A3) & Integer.MAX_VALUE;
        put(
                zip,
                BASE + "worldgen/structure_set/" + structure + ".json",
                """
{"structures":[{"structure":"ruilin:%s","weight":1}],
 "placement":{"type":"minecraft:random_spread","spacing":%d,"separation":%d,"spread_type":"linear",
   "salt":%d,"frequency":%s,"exclusion_zone":{"other_set":"minecraft:villages","chunk_count":8}}}
"""
                        .formatted(
                                structure,
                                spacing,
                                separation,
                                salt,
                                Double.toString(((Number) frequency).doubleValue())));
    }

    Output generate() throws Exception {
        init();
        var cfg = load(home.resolve("config.yml"));
        boolean active = flag(cfg, "enabled");
        boolean craftEngine = optionalFlag(cfg, "craftengine", false);
        Map<String, Integer> local = Map.of();
        var used = new TreeMap<String, Integer>();
        List<Path> folders = subdirectories(buildings);
        require(folders.size() <= 128, "建筑目录最多 128 个");
        List<String> info = new ArrayList<>();
        var houses = new StringJoiner(",\n");
        JournalIndex index = new JournalIndex();
        boolean hasData = false;
        ContentPacks content;
        Path tmp = Files.createTempFile(home, ".building-", ".tmp"),
                dst = home.resolve("generated.zip");
        try {
            try (var zip =
                    new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                put(zip, "pack.mcmeta", META);
                Set<String> occupied = new HashSet<>();
                if (active) hasData = putModules(zip, info, index, occupied) > 0;
                content = ContentPacks.load(home, craftEngine, occupied);
                for (var res : content.resources.entrySet()) {
                    if (active || !res.getKey().contains("/worldgen/structure_set/")) {
                        put(zip, res.getKey(), res.getValue());
                        hasData = true;
                    }
                }
                if (!content.sources.isEmpty() || content.recovered)
                    info.add(
                            "内容包 / Content packs "
                                    + content.sources.size()
                                    + " · "
                                    + (content.recovered ? "已回退 / Fallback" : "当前配置 / Current"));
                info.addAll(content.reports);
                for (Path folder : folders) {
                    String id = folder.getFileName().toString();
                    try {
                        require(id.matches("[a-z0-9][a-z0-9_]{0,47}"), "文件夹名限小写英文、数字、下划线");
                        var settings = load(folder.resolve("building.yml"));
                        boolean spawn = flag(settings, "enabled") && active;
                        boolean chest = flag(settings, "chest-loot");
                        String lootId = "ruilin:chests/plains_" + id;
                        // Keep loot tables available for previously generated unopened chests.
                        if (chest) {
                            String table = loot(settings, lootId);
                            require(
                                    craftEngine || !table.contains("craftengine:item"),
                                    "自定义物品需要在 config.yml 中启用 craftengine");
                            put(zip, BASE + "loot_table/chests/plains_" + id + ".json", table);
                            hasData = true;
                        }
                        if (!spawn) {
                            info.add(id + " · 已暂停 / Disabled");
                            continue;
                        }
                        int weight = integer(settings.get("weight"), 1, 150, "住宅权重");
                        boolean independent = optionalFlag(settings, "independent", false);
                        boolean cabinetLoot = optionalFlag(settings, "cabinet-loot", false);
                        Path source = folder.resolve("ce-states.json");
                        Map<Integer, String> exported = Map.of();
                        if (Files.isRegularFile(source)) {
                            require(craftEngine, "ce-states.json 需要在 config.yml 中启用 craftengine");
                            exported = invert(states(load(source)));
                            if (local.isEmpty()) local = current();
                        }
                        var res =
                                House.convert(
                                        bytes(folder.resolve("house.nbt"), 8 * 1024 * 1024),
                                        (String) settings.getOrDefault("entrance", "auto"),
                                        chest ? lootId : null,
                                        cabinetLoot,
                                        exported,
                                        local);
                        for (var state : exported.values())
                            if (local.containsKey(state)) used.put(state, local.get(state));
                        put(zip, BASE + "structure/village/plains/" + id + ".nbt", res.bytes());
                        String el = HOUSE.formatted(id, weight);
                        houses.add(el);
                        String probe =
                                "{\"elements\":["
                                        + HOUSE.formatted(id, 1)
                                        + "],\"fallback\":\"minecraft:empty\"}";
                        put(zip, BASE + "worldgen/template_pool/test/" + id + ".json", probe);
                        if (independent) putIndependent(zip, id, settings);
                        index.house(id, settings, independent, chest, weight);
                        hasData = true;
                        info.add(
                                id
                                        + " · 权重 / Weight "
                                        + weight
                                        + " · 独立生成 / Standalone "
                                        + independent
                                        + " · 橱柜 / Cabinet "
                                        + res.cabinetReward()
                                        + " · CE 方块 / CE blocks "
                                        + res.custom()
                                        + " · 耕地 / Farmland "
                                        + res.farms()
                                        + " · 战利品箱 / Loot chests "
                                        + res.chests()
                                        + " · 村民 / Villagers "
                                        + res.villagers()
                                        + " · 盔甲架 / Armor stands "
                                        + res.stands());
                    } catch (Exception ex) {
                        throw new IOException("buildings/" + id + " · " + ex.getMessage(), ex);
                    }
                }
                if (houses.length() > 0) {
                    String base = vanillaPool();
                    require(
                            reader.load(base).get("elements") instanceof List<?> elements
                                    && !elements.isEmpty(),
                            "平原住宅池缺少 elements");
                    int i = base.indexOf('[', base.indexOf("\"elements\"")) + 1;
                    require(i > 0, "原版住宅池无效");
                    put(
                            zip,
                            POOL,
                            base.substring(0, i) + "\n" + houses + ",\n" + base.substring(i));
                }
            }
            try {
                Files.move(
                        tmp,
                        dst,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
            }
            return new Output(
                    dst,
                    List.copyOf(info),
                    Map.copyOf(used),
                    houses.length() > 0,
                    craftEngine,
                    hasData,
                    index.snapshot(),
                    content);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
