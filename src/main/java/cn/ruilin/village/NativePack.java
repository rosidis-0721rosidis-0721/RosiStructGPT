package cn.ruilin.village;

import static cn.ruilin.village.Nbt.*;
import static cn.ruilin.village.PackStore.*;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Format 2. Read a scoped set of native world generation assets without extracting any files. */
final class NativePack {
    private final ContentPacks out;
    private final Source pack;
    private final String prefix, base;
    private final Set<String> links = new HashSet<>();
    private final Set<String> placed = new HashSet<>();
    private final Set<String> structureKeys = new HashSet<>();
    private final Set<String> expected = new HashSet<>(), markers = new HashSet<>();
    private final Map<String, String> regions = new HashMap<>();
    private int count;
    private static final String MARK = "rosistructgpt.arena.";

    NativePack(ContentPacks out, Source pack) {
        this.out = out;
        this.pack = pack;
        String ns = pack.id().split(":")[0];
        prefix = ns + ":";
        base = "data/" + ns + "/";
    }

    static void read(ContentPacks dest, Source src, Map<String, Object> structures)
            throws Exception {
        NativePack v = new NativePack(dest, src);
        for (var file : src.files().entrySet()) {
            if (file.getKey().equals("pack.yml")) continue;
            String key = file.getKey().substring(v.base.length());
            byte[] bytes = file.getValue();
            if (key.endsWith(".nbt")) {
                bytes = v.prepare(bytes);
                v.count++;
            } else v.check(key, bytes);
            dest.emit(file.getKey(), bytes);
        }
        require(v.count > 0 && v.structureKeys.equals(structures.keySet()), "原生结构及清单不一致");
        require(
                v.placed.equals(v.structureKeys),
                "Every declared structure must be included in a structure set");
        for (String target : v.links)
            require(src.files().containsKey(target), "原生资源引用缺失 " + target);
        for (var row : structures.entrySet()) {
            String id = v.prefix + row.getKey();
            require(
                    id.matches(ID) && dest.ids.add(id) && dest.ids.size() <= 512,
                    "重复或非法内容 ID " + id);
            var cfg = map(row.getValue(), id);
            fields(cfg, "name section journal codex encounter");
            var section = ContentPacks.text(cfg, "section", "overworld");
            require(Set.of("overworld", "nether", "end").contains(section), "原生图鉴维度错误");
            var journal =
                    ContentPacks.page(cfg, ContentPacks.text(cfg, "name", row.getKey()), "MAP");
            journal.put("keys", List.of(id));
            journal.put("section", section);
            journal.remove("dimensions");
            require(
                    section.equals(v.regions.get(row.getKey())),
                    "Biome does not match section: " + id);
            boolean sync =
                    Composer.flag(
                            new HashMap<>(Map.of("codex", cfg.getOrDefault("codex", true))),
                            "codex");
            if (sync) dest.pages.put(id, journal);
            if (cfg.containsKey("encounter")) {
                var e = map(cfg.get("encounter"), "encounter");
                fields(e, "id profile journal");
                String actor = v.prefix + string(e.get("id"), "encounter.id");
                require(
                        actor.matches(ID) && dest.ids.add(actor),
                        "Duplicate or invalid actor ID " + actor);
                var props = map(e.get("profile"), "profile");
                Rules.validateFields(props);
                var profile = Encounter.Profile.read(actor, props);
                for (String type : List.of(profile.cost(), profile.reward())) Rules.item(type);
                v.expected.add(actor);
                dest.profiles.put(actor, Map.copyOf(props));
                var page = ContentPacks.page(e, profile.name(), "IRON_SWORD");
                require(
                        !page.containsKey("section") && !page.containsKey("dimensions"),
                        "Boss inherits its parent section");
                page.put("parent", id);
                page.put("detect", "encounter:" + actor);
                if (sync) dest.bossPages.put(actor, page);
            }
        }
        require(v.expected.equals(v.markers), "Declared encounters and template markers differ");
        dest.reports.add(
                src.id()
                        + " v"
                        + src.version()
                        + " · Format 2 · "
                        + v.count
                        + " templates · "
                        + v.markers.size()
                        + " encounters");
    }

    private static String region(String biome) {
        return switch (biome) {
            case "minecraft:the_end",
                    "minecraft:end_highlands",
                    "minecraft:end_midlands",
                    "minecraft:small_end_islands",
                    "minecraft:end_barrens" ->
                    "end";
            case "minecraft:nether_wastes",
                    "minecraft:crimson_forest",
                    "minecraft:warped_forest",
                    "minecraft:soul_sand_valley",
                    "minecraft:basalt_deltas" ->
                    "nether";
            default -> "overworld";
        };
    }

    private void refer(String type, String ref) {
        require(ref.startsWith(prefix), "只允许本包引用 " + ref);
        links.add(
                base
                        + type
                        + "/"
                        + ref.substring(prefix.length())
                        + (type.equals("structure") ? ".nbt" : ".json"));
    }

    private void check(String key, byte[] bytes) {
        require(bytes.length <= 524288, "JSON 过大");
        String text = new String(bytes, StandardCharsets.UTF_8);
        try {
            var reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(text));
            reader.setStrictness(com.google.gson.Strictness.STRICT);
            require(
                    com.google.gson.JsonParser.parseReader(reader).isJsonObject()
                            && reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT,
                    "Invalid JSON: " + key);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException(key, e);
        }
        var obj = VillageBootstrap.parse(text);
        if (key.startsWith("worldgen/structure/")) {
            require("minecraft:jigsaw".equals(obj.get("type")), "只支持原版拼图结构");
            String name = key.substring("worldgen/structure/".length(), key.length() - 5);
            structureKeys.add(name);
            Composer.integer(obj.get("max_distance_from_center"), 1, 116, "拼图半径");
            Composer.integer(obj.get("size"), 0, 7, "拼图深度");
            require(obj.get("biomes") instanceof List<?> l && !l.isEmpty(), "请提供群系列表");
            for (Object b : (List<?>) obj.get("biomes")) {
                String id = string(b, "biome");
                require(id.matches("minecraft:[a-z0-9_]+"), "无效群系");
                ContentPacks.known(org.bukkit.block.Biome.class, id.substring(10));
                String region = region(id);
                String prior = regions.putIfAbsent(name, region);
                require(prior == null || prior.equals(region), "Mixed biome dimensions");
            }
            refer("worldgen/template_pool", string(obj.get("start_pool"), "start_pool"));
        } else if (key.startsWith("worldgen/structure_set/")) {
            require(
                    obj.get("structures") instanceof List<?> entries && !entries.isEmpty(),
                    "Empty structure set");
            for (Object r : (List<?>) obj.get("structures")) {
                var entry = map(r, "entry");
                String name = string(entry.get("structure"), "structure");
                Composer.integer(entry.get("weight"), 1, Integer.MAX_VALUE, "weight");
                refer("worldgen/structure", name);
                placed.add(name.substring(prefix.length()));
            }
            var m = map(obj.get("placement"), "placement");
            require("minecraft:random_spread".equals(m.get("type")), "不支持的布局");
            int spacing = Composer.integer(m.get("spacing"), 12, 4096, "spacing");
            Composer.integer(m.get("separation"), 1, spacing - 1, "separation");
            require(
                    out.salts.add(Composer.integer(m.get("salt"), 0, Integer.MAX_VALUE, "salt")),
                    "重复布局种子");
            double freq = ((Number) m.getOrDefault("frequency", 1.0)).doubleValue();
            require(freq > 0 && freq <= 1, "frequency 超界");
        } else if (key.startsWith("worldgen/template_pool/")) {
            require("minecraft:empty".equals(obj.get("fallback")), "应使用空回退池");
            var list = (List<?>) obj.get("elements");
            require(!list.isEmpty() && list.size() <= 64, "模板池数量超界");
            for (var o : list) {
                var row = map(o, "pool");
                Composer.integer(row.get("weight"), 1, 150, "weight");
                var e = map(row.get("element"), "element");
                require(
                        "minecraft:single_pool_element".equals(e.get("element_type"))
                                && "rigid".equals(e.get("projection"))
                                && "minecraft:empty".equals(e.get("processors")),
                        "仅支持原生刚性单模板");
                refer("structure", string(e.get("location"), "location"));
            }
        } else {
            fields(obj, "type pools random_sequence");
            require("minecraft:chest".equals(obj.get("type")), "只接受容器表");
            for (var pool : (List<?>) obj.get("pools")) {
                var p = map(pool, "pool");
                fields(p, "rolls conditions entries");
                for (var entry : (List<?>) p.get("entries")) {
                    var item = map(entry, "item");
                    fields(item, "name type weight functions");
                    String name = string(item.get("name"), "item");
                    require(
                            name.matches("[a-z0-9_]+:[a-z0-9_]+")
                                    && !name.endsWith("banner_pattern"),
                            "非法物品 " + name);
                    if (name.startsWith("minecraft:")) {
                        require("minecraft:item".equals(item.get("type")), "原版物品类型错误");
                        ContentPacks.known(org.bukkit.inventory.ItemType.class, name.substring(10));
                    } else require("craftengine:item".equals(item.get("type")), "CE 物品类型错误");
                    for (var f : (List<?>) item.getOrDefault("functions", List.of()))
                        require(
                                "minecraft:set_count".equals(map(f, "function").get("function")),
                                "只允许修改数量");
                }
            }
        }
    }

    private byte[] prepare(byte[] bytes) throws Exception {
        Tag n = decode(bytes);
        require(n.num("DataVersion") == 4671 && !n.containsKey("palettes"), "原生模板版本不符");
        var dim = House.P.from(n.list("size"));
        for (int a : List.of(dim.x(), dim.y(), dim.z())) require(a >= 1 && a <= 48, "模板每轴最多 48 格");
        var pal = n.list("palette");
        for (var obj : pal) {
            var state = (Tag) obj;
            String id = state.str("Name");
            checkType(id);
        }
        var positions = new HashSet<House.P>();
        require(!n.list("blocks").isEmpty() && n.list("blocks").size() <= 48 * 48 * 48, "异常模板块数");
        for (var raw : n.list("blocks")) {
            Tag b = (Tag) raw;
            var point = House.P.from(b.list("pos"));
            require(
                    point.x() >= 0
                            && point.y() >= 0
                            && point.z() >= 0
                            && point.x() < dim.x()
                            && point.y() < dim.y()
                            && point.z() < dim.z()
                            && positions.add(point),
                    "模板方块越界或重复");
            String id = ((Tag) pal.get(b.num("state"))).str("Name");
            if (id.equals("minecraft:jigsaw")) {
                Tag j = b.tag("nbt");
                String pool = j.str("pool");
                if (!pool.equals("minecraft:empty")) refer("worldgen/template_pool", pool);
                checkType(j.str("final_state"));
                j.keySet()
                        .retainAll(
                                Set.of(
                                        "id",
                                        "pool",
                                        "target",
                                        "name",
                                        "joint",
                                        "final_state",
                                        "selection_priority",
                                        "placement_priority"));
                j.put("id", id);
            } else if ((id.equals("minecraft:chest") || id.equals("minecraft:barrel"))
                    && b.containsKey("nbt")) {
                String loot = b.tag("nbt").str("LootTable");
                refer("loot_table", loot);
                b.put("nbt", tag("id", id, "LootTable", loot));
            } else if (id.equals("minecraft:conduit")) b.put("nbt", tag("id", id));
            else b.remove("nbt");
        }
        require(n.list("entities").size() <= 32, "每个模块实体过多");
        for (var raw : n.list("entities")) {
            Tag e = (Tag) raw;
            Tag data = e.tag("nbt");
            String id = data.str("id");
            boolean actor = id.equals("minecraft:marker");
            boolean local =
                    Set.of("minecraft:piglin", "minecraft:strider", "minecraft:hoglin")
                            .contains(id);
            require(
                    actor
                            || local
                            || Set.of("minecraft:villager", "minecraft:cat", "minecraft:iron_golem")
                                    .contains(id),
                    "Unsupported template entity " + id);
            var bp = House.P.from(e.list("blockPos"));
            require(positions.contains(bp) && e.list("pos").size() == 3, "实体位置无效");
            int i = 0;
            for (int v : List.of(bp.x(), bp.y(), bp.z()))
                require(Math.floor((Double) e.list("pos").get(i++)) == v, "实体坐标不匹配");
            if (actor) {
                var tags = data.list("Tags");
                require(
                        tags.size() == 1 && tags.getFirst() instanceof String,
                        "Expected exactly one encounter tag");
                String tagName = (String) tags.getFirst();
                require(tagName.startsWith(MARK + prefix), "Marker outside namespace");
                String key = tagName.substring(MARK.length());
                require(
                        key.matches(ID) && markers.add(key),
                        "Invalid or repeated encounter marker " + key);
                data.clear();
                data.put("id", id);
                data.put("Tags", tags);
                continue;
            }
            if (local) {
                data.clear();
                data.put("id", id);
                data.put("PersistenceRequired", (byte) 1);
                continue;
            }
            data.keySet()
                    .retainAll(
                            Set.of(
                                    "id",
                                    "Rotation",
                                    "VillagerData",
                                    "Age",
                                    "Xp",
                                    "PersistenceRequired",
                                    "PlayerCreated",
                                    "variant"));
            if (id.equals("minecraft:villager")) {

                data.tag("VillagerData").keySet().retainAll(Set.of("type", "level", "profession"));
            }
        }
        return encode(n);
    }

    static void checkType(String id) {
        require(
                id.matches("minecraft:[a-z0-9_]+")
                        && !id.contains("command_block")
                        && !Set.of(
                                        "minecraft:structure_block",
                                        "minecraft:spawner",
                                        "minecraft:trial_spawner")
                                .contains(id),
                "不支持原生方块 " + id);
        ContentPacks.known(org.bukkit.block.BlockType.class, id.substring(10));
    }
}
