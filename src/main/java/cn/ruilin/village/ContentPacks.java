package cn.ruilin.village;

import static cn.ruilin.village.Nbt.*;
import static cn.ruilin.village.PackStore.*;

import org.yaml.snakeyaml.Yaml;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Format 1. No loose datapack code or arbitrary file paths. */
final class ContentPacks {
    final Map<String, Source> sources;
    final Map<String, byte[]> resources = new TreeMap<>();
    final Map<String, Map<String, Object>> profiles = new TreeMap<>();
    final Map<String, Object> pages = new TreeMap<>(), bossPages = new TreeMap<>();
    final List<String> reports = new ArrayList<>();
    final Set<String> ids = new HashSet<>();
    final Set<Integer> salts = new HashSet<>();
    final PackStore store;
    boolean recovered;
    private int size;

    static ContentPacks load(Path home, boolean ce, Set<String> occupied) throws Exception {
        PackStore store = new PackStore(home);
        try {
            var incoming = store.readAll(false);
            store.checkVersions(incoming);
            return new ContentPacks(store, incoming, ce, occupied);
        } catch (Exception ex) {
            String problem = "内容包拒绝 · " + ex.getMessage();
            ContentPacks prior;
            try {
                prior = new ContentPacks(store, store.readAll(true), ce, occupied);
            } catch (Exception old) {
                try {
                    prior = new ContentPacks(store, Map.of(), ce, occupied);
                } catch (Exception needed) {
                    throw new IOException(problem + "，恢复失败 " + old.getMessage(), ex);
                }
                problem += "；无法读取快照，仅启用原有内容";
            }
            prior.recovered = true;
            prior.reports.add(problem + " · 请修正 packs 后重启");
            System.getLogger("RosiStructGPT").log(System.Logger.Level.WARNING, problem);
            return prior;
        }
    }

    void releaseBinaries() {
        resources.clear();
        for (var entry : sources.values()) entry.files().clear();
    }

    void commit() throws IOException {
        if (!recovered) store.commit(sources);
    }

    ContentPacks(PackStore store, Map<String, Source> packs, boolean ce, Set<String> occupied)
            throws Exception {
        this.store = store;
        this.sources = packs;
        for (Source p : packs.values()) {
            try {
                var structures = map(p.manifest().get("structures"), "structures");
                require(!structures.isEmpty() && structures.size() <= 64, "每包 1 到 64 个建筑");
                for (var row : structures.entrySet()) {
                    String id = p.id().split(":")[0] + ":" + row.getKey();
                    require(id.matches(ID) && ids.add(id) && ids.size() <= 512, "重复或非法内容 ID " + id);
                    try {
                        build(p, id, map(row.getValue(), id));
                    } catch (Exception ex) {
                        throw new IOException(id + " / " + ex.getMessage(), ex);
                    }
                }
                reports.add(
                        p.id()
                                + " v"
                                + p.version()
                                + " · "
                                + p.manifest().get("authors")
                                + " · 建筑 "
                                + structures.size());
            } catch (Exception ex) {
                throw new IOException(p.id() + " / " + ex.getMessage(), ex);
            }
        }
        Path dir = store.home.resolve("encounters/sites");
        if (Files.isDirectory(dir))
            try (var list = Files.list(dir)) {
                for (Path f : list.filter(x -> x.toString().endsWith(".properties")).toList()) {
                    Properties prop = new Properties();
                    try (var in = Files.newBufferedReader(f)) {
                        prop.load(in);
                    }
                    String id = prop.getProperty("profile", "");
                    require(
                            !id.contains(":") || profiles.containsKey(id),
                            "已有场地引用首领 " + id + "，不可直接移除");
                }
            }
        for (var row : resources.entrySet()) {
            require(!occupied.contains(row.getKey()), "重复资源 / Duplicate resource " + row.getKey());
            if (!ce && row.getKey().contains("/loot_table/"))
                require(
                        !new String(row.getValue(), StandardCharsets.UTF_8)
                                .contains("craftengine:item"),
                        "CE 物品需启用 craftengine / Enable craftengine for CE items");
        }
        checkLocal();
    }

    private void checkLocal() throws IOException {
        if (resources.isEmpty()) return;
        Properties props = new Properties();
        Path server = Path.of("server.properties");
        if (Files.isRegularFile(server))
            try (var in = Files.newInputStream(server)) {
                props.load(in);
            }
        Path local = Path.of(props.getProperty("level-name", "world")).resolve("datapacks");
        if (!Files.isDirectory(local)) return;
        try (var files = Files.list(local)) {
            for (Path path : files.toList()) {
                if (Files.isDirectory(path)) {
                    for (String name : resources.keySet())
                        require(!Files.exists(path.resolve(name)), "世界包冲突 " + path + " " + name);
                } else if (path.toString().endsWith(".zip")) {
                    try (var zip = new ZipFile(path.toFile())) {
                        for (String name : resources.keySet())
                            require(zip.getEntry(name) == null, "世界包冲突 " + path + " " + name);
                    }
                }
            }
        }
    }

    String journal() {
        return new Yaml().dump(Map.of("structures", pages, "bosses", bossPages));
    }

    void emit(String path, Object data) {
        byte[] bytes =
                data instanceof byte[] raw ? raw : data.toString().getBytes(StandardCharsets.UTF_8);
        require((size += bytes.length) <= TOTAL, "生成的资源超过 64 MiB");
        require(resources.putIfAbsent(path, bytes) == null, "资源路径冲突 " + path);
    }

    private static void known(Class<?> type, String name) {
        try {
            var field = type.getField(name.toUpperCase(Locale.ROOT));
            require(type.isAssignableFrom(field.getType()), "原版资源类型错误 " + name);
        } catch (NoSuchFieldException ex) {
            throw new IllegalArgumentException("1.21.11 无此原版资源 " + name);
        }
    }

    static String text(Map<String, Object> m, String key, String fallback) {
        return string(m.getOrDefault(key, fallback), key);
    }

    static int num(Map<String, Object> m, String k, int def, int lo, int hi) {
        return Composer.integer(m.getOrDefault(k, def), lo, hi, k);
    }

    private static Map<String, Object> page(
            Map<String, Object> node, String fallback, String icon) {
        var page = map(node.getOrDefault("journal", Map.of()), "journal");
        fields(page, "name where icon section dimensions story rules loot secret unlock price");
        if (page.containsKey("price")) {
            var cost = map(page.get("price"), "price");
            require(!cost.isEmpty() && cost.size() <= 8, "寻迹材料需要 1 到 8 项");
            for (var m : cost.entrySet()) {
                require(m.getKey().matches("[A-Z0-9_]+") && !m.getKey().equals("AIR"), "寻迹材料无效");
                known(org.bukkit.inventory.ItemType.class, m.getKey());
                Composer.integer(m.getValue(), 1, 2304, "price");
            }
        }
        page.putIfAbsent("name", fallback);
        page.putIfAbsent("icon", icon);
        require(string(page.get("name"), "name").length() <= 24, "图鉴名称过长");
        for (String key : List.of("where", "story", "rules", "loot", "secret"))
            if (page.containsKey(key)) string(page.get(key), key);
        String item = string(page.get("icon"), "icon");
        require(
                item.matches("[A-Z0-9_]+")
                        && !item.equals("AIR")
                        && !item.contains("BANNER_PATTERN"),
                "无效图标");
        known(org.bukkit.inventory.ItemType.class, item);
        return page;
    }

    private void build(Source p, String id, Map<String, Object> row) throws Exception {
        fields(
                row,
                "name template parts depth section biomes height spacing separation salt frequency"
                        + " loot boss journal codex");
        String ns = id.split(":")[0], key = id.split(":")[1], base = "data/" + ns + "/";
        String section = text(row, "section", "overworld");
        require(Set.of("overworld", "end", "nether").contains(section), "section 不支持");
        String name = text(row, "name", key);
        var page = page(row, name, "MAP");
        page.put("section", section);
        page.remove("dimensions");
        page.put("keys", List.of(id));
        Object raw = row.get("biomes");
        require(raw instanceof List<?> l && !l.isEmpty() && l.size() <= 64, "需要 biomes 列表");
        var biomes = new StringJoiner(",", "[", "]");
        for (Object value : (List<?>) raw) {
            String biome = string(value, "biome");
            require(biome.matches("minecraft:[a-z0-9_]+"), "需要原版群系 ID");
            known(org.bukkit.block.Biome.class, biome.substring(10));
            String expected =
                    switch (biome.substring(10)) {
                        case "the_end",
                                "end_highlands",
                                "end_midlands",
                                "small_end_islands",
                                "end_barrens" ->
                                "end";
                        case "nether_wastes",
                                "crimson_forest",
                                "warped_forest",
                                "soul_sand_valley",
                                "basalt_deltas" ->
                                "nether";
                        default -> "overworld";
                    };
            require(section.equals(expected), "群系与维度不符 " + biome);
            biomes.add("\"" + biome + "\"");
        }
        int spacing = num(row, "spacing", 80, 12, 4096),
                sep = num(row, "separation", spacing / 2, 1, spacing - 1);
        int salt = num(row, "salt", id.hashCode() & Integer.MAX_VALUE, 0, Integer.MAX_VALUE);
        require(salts.add(salt), "重复布局盐值 " + salt + "，请设置独立 salt");
        Object prob = row.getOrDefault("frequency", 1.0);
        require(
                prob instanceof Number n && n.doubleValue() > 0 && n.doubleValue() <= 1,
                "frequency 必须大于 0 且不超过 1");
        int height = num(row, "height", 0, -64, 319);
        require(
                !section.equals("nether")
                        || row.containsKey("height") && height >= 1 && height < 126,
                "下界请提供绝对 height");
        require(
                !section.equals("end") || !row.containsKey("height") || height >= 0 && height < 256,
                "末地 height 超界");
        int depth = num(row, "depth", 1, 1, 7);
        Map<String, String> templates = new LinkedHashMap<>();
        templates.put(key, string(row.get("template"), "template"));
        for (var child : map(row.getOrDefault("parts", Map.of()), "parts").entrySet()) {
            require(
                    child.getKey().matches("[a-z][a-z0-9_]{0,31}")
                            && templates.putIfAbsent(
                                            child.getKey(), string(child.getValue(), "part"))
                                    == null,
                    "子模块名称重复或非法");
        }
        require(templates.size() <= 32, "单个结构模板过多");
        String loot = null;
        if (row.containsKey("loot")) {
            var table = map(row.get("loot"), "loot");
            fields(table, "rolls items bonus-percent bonus");
            for (String field : List.of("items", "bonus"))
                if (table.containsKey(field)) {
                    for (Object spec : (List<?>) table.get(field)) {
                        String keyId = spec.toString().trim().split(" ")[0];
                        if (keyId.startsWith("minecraft:"))
                            known(org.bukkit.inventory.ItemType.class, keyId.substring(10));
                    }
                }
            loot = ns + ":chests/" + key;
            emit(base + "loot_table/chests/" + key + ".json", Composer.loot(table, loot));
            page.put("chests", List.of(loot));
        }
        boolean sync =
                Composer.flag(
                        new HashMap<>(Map.of("codex", row.getOrDefault("codex", true))), "codex");
        if (sync) pages.put(id, page);
        String boss = null;
        List<?> at = null;
        if (row.containsKey("boss")) {
            var b = map(row.get("boss"), "boss");
            fields(b, "id at profile journal");
            boss = ns + ":" + string(b.get("id"), "boss.id");
            require(boss.matches(ID) && ids.add(boss), "重复或非法首领 ID " + boss);
            require(b.get("at") instanceof List<?> pos && pos.size() == 3, "首领需要 at: [x,y,z]");
            at = (List<?>) b.get("at");
            var cfg = map(b.get("profile"), "profile");
            fields(
                    cfg,
                    "name appearance skin mode dialogue reply max-revivals start-lines defeat-lines"
                        + " accept decline countdown reset-seconds radius below above core health"
                        + " damage interval-ticks cost amount reward quantity");
            var profile = Encounter.Profile.read(boss, cfg);
            for (String type : List.of(profile.cost(), profile.reward())) {
                require(!type.contains("BANNER_PATTERN") && !type.equals("AIR"), "奖励或材料无效");
                known(org.bukkit.inventory.ItemType.class, type);
            }
            profiles.put(boss, Map.copyOf(cfg));
            var bp = page(b, profile.name(), "IRON_SWORD");
            bp.put("parent", id);
            bp.put("detect", "encounter:" + boss);
            require(!bp.containsKey("section") && !bp.containsKey("dimensions"), "首领继承建筑板块");
            if (sync) bossPages.put(boss, bp);
        }
        int boxes = 0;
        for (var t : templates.entrySet()) {
            String part = t.getKey(), file = t.getValue();
            require(
                    file.matches("templates/[a-z][a-z0-9_]{0,47}[.]nbt")
                            && p.files().containsKey(file),
                    "缺少模板 " + file);
            Tag data = decode(p.files().get(file));
            boxes +=
                    prepare(data, loot, key.equals(part) ? boss : null, at, ns, templates.keySet());
            emit(base + "structure/" + part + ".nbt", encode(data));
            emit(
                    base + "worldgen/template_pool/" + part + ".json",
                    """
{"fallback":"minecraft:empty","elements":[{"weight":1,"element":{"element_type":"minecraft:single_pool_element","location":"%s:%s","projection":"rigid","processors":"minecraft:empty"}}]}
"""
                            .formatted(ns, part));
        }
        require(loot == null || boxes > 0, "定义了 loot 但没有单箱或木桶");
        emit(
                base + "worldgen/structure/" + key + ".json",
                """
{"type":"minecraft:jigsaw","biomes":%s,"step":"surface_structures","spawn_overrides":{},"terrain_adaptation":"none","start_pool":"%s","size":%d,"start_height":{"absolute":%d},%s"max_distance_from_center":96,"use_expansion_hack":false}
"""
                        .formatted(
                                biomes,
                                id,
                                depth,
                                height,
                                row.containsKey("height")
                                        ? ""
                                        : "\"project_start_to_heightmap\":\"WORLD_SURFACE_WG\","));
        emit(
                base + "worldgen/structure_set/" + key + ".json",
                """
{"structures":[{"structure":"%s","weight":1}],"placement":{"type":"minecraft:random_spread","spacing":%d,"separation":%d,"salt":%d,"frequency":%s}}
"""
                        .formatted(
                                id,
                                spacing,
                                sep,
                                salt,
                                Double.toString(((Number) prob).doubleValue())));
        page.putIfAbsent(
                "where",
                section
                        + " · "
                        + String.join(
                                "、", ((List<?>) raw).stream().map(Object::toString).toList()));
        page.putIfAbsent(
                "rules",
                "网格 "
                        + spacing
                        + " 区块，间隔参数 "
                        + sep
                        + "，候选通过率 "
                        + Math.round(((Number) prob).doubleValue() * 100)
                        + "%。");
    }

    private static int prepare(
            Tag data, String loot, String boss, List<?> at, String ns, Set<String> pools) {
        require(
                data.num("DataVersion") == 4671 && !data.containsKey("palettes"),
                "请使用 1.21.11 单调色板模板");
        var dim = House.P.from(data.list("size"));
        require(
                dim.x() >= 1
                        && dim.x() <= 48
                        && dim.z() >= 1
                        && dim.z() <= 48
                        && dim.y() >= 1
                        && dim.y() <= 48,
                "每段模板每轴 1~48 格");
        var palette = data.list("palette");
        var blocks = data.list("blocks");
        require(!blocks.isEmpty() && blocks.size() <= 48 * 48 * 48 && !palette.isEmpty(), "无效方块数量");
        require(data.list("entities").isEmpty(), "外部模板导出时关闭包含实体，交互首领使用 boss.at");
        for (Object raw : palette) {
            String id = ((Tag) raw).str("Name");
            require(id.matches("minecraft:[a-z0-9_]+"), "非原版模板方块 " + id);
            known(org.bukkit.block.BlockType.class, id.substring(10));
        }
        int boxes = 0;
        Map<House.P, String> seen = new HashMap<>();
        for (Object v : blocks) {
            Tag b = (Tag) v;
            var pos = House.P.from(b.list("pos"));
            require(
                    pos.x() >= 0
                            && pos.y() >= 0
                            && pos.z() >= 0
                            && pos.x() < dim.x()
                            && pos.y() < dim.y()
                            && pos.z() < dim.z(),
                    "方块越界");
            var state = (Tag) palette.get(b.num("state"));
            String type = state.str("Name");
            require(
                    type.matches("minecraft:[a-z0-9_]+")
                            && !type.contains("command_block")
                            && !Set.of(
                                            "minecraft:structure_block",
                                            "minecraft:spawner",
                                            "minecraft:trial_spawner")
                                    .contains(type),
                    "不支持模板方块 " + type);
            require(seen.put(pos, type) == null, "坐标重复 " + pos);
            if (type.equals("minecraft:jigsaw")) {
                Tag j = b.tag("nbt");
                String pool = j.str("pool");
                require(
                        pool.equals("minecraft:empty")
                                || (pool.startsWith(ns + ":")
                                        && pools.contains(pool.substring(ns.length() + 1))),
                        "未声明拼图池 " + pool);
                require(
                        j.str("final_state").matches("minecraft:[a-z0-9_]+(\\[[a-z_0-9=,]+\\])?"),
                        "拼图 final_state 无效");
                String end = j.str("final_state").split("\\[")[0];
                known(org.bukkit.block.BlockType.class, end.substring(10));
                require(
                        !end.contains("command_block")
                                && !end.endsWith("structure_block")
                                && !end.contains("spawner"),
                        "不支持拼图替换方块");
                j.keySet()
                        .retainAll(
                                Set.of(
                                        "id",
                                        "pool",
                                        "name",
                                        "target",
                                        "joint",
                                        "final_state",
                                        "selection_priority",
                                        "placement_priority"));
                j.put("id", "minecraft:jigsaw");
            } else {
                b.remove("nbt");
                if (loot != null
                        && (type.equals("minecraft:barrel") || type.equals("minecraft:chest"))) {
                    if (type.endsWith("chest") && state.containsKey("Properties"))
                        require(
                                "single"
                                        .equals(
                                                state.tag("Properties")
                                                        .getOrDefault("type", "single")),
                                "仅支持单箱");
                    b.put("nbt", tag("id", type, "LootTable", loot));
                    boxes++;
                }
            }
        }
        if (boss != null) {
            House.P p = new House.P((int) at.get(0), (int) at.get(1), (int) at.get(2));
            String floor = seen.get(new House.P(p.x(), p.y() - 1, p.z()));
            require(
                    floor != null
                            && !Set.of(
                                            "minecraft:air",
                                            "minecraft:water",
                                            "minecraft:lava",
                                            "minecraft:structure_void")
                                    .contains(floor),
                    "首领脚下没有支撑");
            for (int h = 0; h < 3; h++)
                require(
                        "minecraft:air".equals(seen.get(new House.P(p.x(), p.y() + h, p.z()))),
                        "首领位置需要连续三格已保存的空气");
            Seq pos = new Seq(6), block = new Seq(3), tags = new Seq(8), entities = new Seq(10);
            pos.addAll(List.of(p.x() + .5, p.y() + .0, p.z() + .5));
            block.addAll(List.of(p.x(), p.y(), p.z()));
            tags.add("rosistructgpt.arena." + boss);
            entities.add(
                    tag(
                            "pos",
                            pos,
                            "blockPos",
                            block,
                            "nbt",
                            tag("id", "minecraft:marker", "Tags", tags)));
            data.put("entities", entities);
        }
        return boxes;
    }
}
