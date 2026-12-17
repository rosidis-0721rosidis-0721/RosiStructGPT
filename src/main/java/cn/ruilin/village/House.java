package cn.ruilin.village;

import static cn.ruilin.village.Nbt.*;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

final class House {
    static final String ENTRANCE = "minecraft:building_entrance";
    static final String REWARD_MARKER = "ruilinvillages.cabinet.v1";
    private static final Pattern CABINET = Pattern.compile("farmersdelight:[a-z0-9_]+_cabinet");

    record Result(
            byte[] bytes,
            int custom,
            int chests,
            int farms,
            int villagers,
            int stands,
            boolean cabinetReward) {}

    static boolean isCabinet(String id) {
        return CABINET.matcher(id).matches();
    }

    record P(int x, int y, int z) {
        static P from(Seq s) {
            require(s.size() == 3 && s.type == 3, "模板坐标格式错误");
            return new P((int) s.get(0), (int) s.get(1), (int) s.get(2));
        }

        boolean edge(P dim, String dir) {
            return switch (dir) {
                case "east" -> x == dim.x - 1;
                case "west" -> x == 0;
                case "south" -> z == dim.z - 1;
                case "north" -> z == 0;
                default -> false;
            };
        }
    }

    static int index(Seq pal, Tag state) {
        int i = pal.indexOf(state);
        if (i >= 0) return i;
        pal.add(state);
        return pal.size() - 1;
    }

    private static final Set<String> CROPS =
            Set.of(
                    "minecraft:wheat",
                    "minecraft:potatoes",
                    "minecraft:carrots",
                    "minecraft:beetroots",
                    "minecraft:pumpkin_stem",
                    "minecraft:melon_stem",
                    "minecraft:torchflower_crop",
                    "minecraft:pitcher_crop",
                    "farmersdelight:cabbages",
                    "farmersdelight:onions",
                    "farmersdelight:tomatoes");

    static Result convert(
            byte[] file,
            String entry,
            String loot,
            boolean cabinetLoot,
            Map<Integer, String> exported,
            Map<String, Integer> local)
            throws IOException {
        Tag root = decode(file);
        require(root.num("DataVersion") == 4671, "仅支持 1.21.11 导出的模板");
        P dim = P.from(root.list("size"));
        require(
                dim.x > 0 && dim.x <= 48 && dim.y > 0 && dim.y <= 48 && dim.z > 0 && dim.z <= 48,
                "单体住宅每轴限 1～48 格");
        require(!root.containsKey("palettes"), "请提供单调色板模板");
        Seq pal = root.list("palette");
        Map<Integer, String> labels = new HashMap<>();
        for (int i = 0; i < pal.size(); i++) {
            Tag s = (Tag) pal.get(i);
            String name = s.str("Name");
            if (name.startsWith("craftengine:custom_")) {
                int old = Integer.parseInt(name.substring("craftengine:custom_".length()));
                String state = exported.get(old);
                require(state != null, "导出映射缺少 " + name);
                String id = state.split("\\[", 2)[0];
                if (id.equals("farmersdelight:rich_soil_farmland")) {
                    pal.set(
                            i,
                            tag("Name", "minecraft:farmland", "Properties", tag("moisture", "7")));
                    continue;
                }
                require(!id.equals("farmersdelight:rich_soil"), "请用普通泥土或原版耕地替代沃土");
                Integer current = local.get(state);
                require(current != null, "当前 CE 缺少 " + state);
                if (state.matches(".*[\\[, ]facing=(north|east|south|west).*")) {
                    for (String d : List.of("north", "south", "east", "west")) {
                        String alt =
                                state.replaceFirst("facing=(north|east|south|west)", "facing=" + d);
                        require(local.containsKey(alt), "CE 缺少旋转状态 " + alt);
                    }
                }
                s.put("Name", "craftengine:custom_" + current);
                labels.put(i, id);
            } else require(name.startsWith("minecraft:"), "无法解析的方块 " + name);
        }
        Map<P, Tag> grid = new HashMap<>();
        for (Object v : root.list("blocks")) {
            Tag b = (Tag) v;
            P p = P.from(b.list("pos"));
            require(
                    p.x >= 0
                            && p.x < dim.x
                            && p.y >= 0
                            && p.y < dim.y
                            && p.z >= 0
                            && p.z < dim.z
                            && grid.put(p, b) == null,
                    "越界或重叠 " + p);
            pal.get(b.num("state"));
        }
        if (!entry.equals("auto")) {
            String[] args = entry.trim().split("\\s+");
            require(args.length == 4, "entrance 格式为 x y z east/west/north/south");
            P p =
                    new P(
                            Integer.parseInt(args[0]),
                            Integer.parseInt(args[1]),
                            Integer.parseInt(args[2]));
            String dir = args[3];
            require(p.edge(dim, dir), "入口必须在建筑朝外的最边缘");
            Tag b = grid.get(p);
            require(b != null && !b.containsKey("nbt"), "入口不可占用方块实体或空缺坐标");
            Tag old = (Tag) pal.get(b.num("state"));
            String end = old.str("Name");
            require(
                    end.startsWith("minecraft:")
                            && !end.contains("jigsaw")
                            && !end.endsWith("_door"),
                    "入口请选择门外的原版台阶或空气");
            if (old.containsKey("Properties")) {
                var attrs = new StringJoiner(",", "[", "]");
                old.tag("Properties").forEach((k, v) -> attrs.add(k + "=" + v));
                end += attrs;
            }
            b.put(
                    "state",
                    index(
                            pal,
                            tag(
                                    "Name",
                                    "minecraft:jigsaw",
                                    "Properties",
                                    tag("orientation", dir + "_up"))));
            b.put(
                    "nbt",
                    tag(
                            "id",
                            "minecraft:jigsaw",
                            "name",
                            ENTRANCE,
                            "target",
                            ENTRANCE,
                            "pool",
                            "minecraft:empty",
                            "joint",
                            "aligned",
                            "final_state",
                            end,
                            "selection_priority",
                            0,
                            "placement_priority",
                            0));
        }
        int connectors = 0, custom = 0, chests = 0, farms = 0, villagers = 0, stands = 0;
        List<P> cabinets = new ArrayList<>();
        for (var cell : grid.entrySet()) {
            P p = cell.getKey();
            Tag b = cell.getValue();
            int idx = b.num("state");
            Tag state = (Tag) pal.get(idx);
            String id = state.str("Name");
            if (labels.containsKey(idx)) custom++;
            if (labels.containsKey(idx) && isCabinet(labels.get(idx))) cabinets.add(p);
            require(!id.equals("minecraft:structure_block"), "结构中残留结构方块 " + p);
            if (id.equals("minecraft:jigsaw")) {
                connectors++;
                Tag meta = b.tag("nbt");
                String facing = state.tag("Properties").str("orientation");
                require(
                        facing.endsWith("_up")
                                && p.edge(dim, facing.split("_")[0])
                                && ENTRANCE.equals(meta.get("name"))
                                && "minecraft:empty".equals(meta.get("pool"))
                                && meta.containsKey("final_state"),
                        "非法住宅入口 " + p);
            }
            if (id.equals("minecraft:farmland")) farms++;
            if (CROPS.contains(labels.getOrDefault(idx, id))) {
                Tag soil = grid.get(new P(p.x, p.y - 1, p.z));
                require(
                        soil != null
                                && ((Tag) pal.get(soil.num("state")))
                                        .str("Name")
                                        .equals("minecraft:farmland"),
                        "作物 " + p + " 下方缺少原版耕地，请连同下层重新导出");
            }
            if (id.equals("minecraft:chest") && loot != null) {
                require("single".equals(state.tag("Properties").get("type")), "随机箱请使用单箱");
                Tag box = (Tag) b.computeIfAbsent("nbt", k -> tag("id", "minecraft:chest"));
                box.remove("Items");
                box.remove("LootTableSeed");
                box.put("LootTable", loot);
                chests++;
            }
        }
        require(connectors == 1, "每栋住宅需要一个入口，当前 " + connectors + " 个，请检查 entrance");
        require(loot == null || chests > 0, "未找到单箱，无箱建筑请设 chest-loot: false");
        for (Object o : root.list("entities")) {
            Tag e = ((Tag) o).tag("nbt");
            e.keySet()
                    .removeIf(
                            k ->
                                    k.startsWith("Paper.")
                                            || k.startsWith("Bukkit.")
                                            || k.startsWith("Spigot.")
                                            || k.startsWith("WorldUUID")
                                            || k.startsWith("UUID")
                                            || k.equals("Pos"));
            if (e.str("id").equals("minecraft:villager")) villagers++;
            if (e.str("id").equals("minecraft:armor_stand")) stands++;
        }
        boolean reward = cabinetLoot && !cabinets.isEmpty();
        if (reward) {
            // Select one cabinet per template. The food is selected per placed house.
            P cabinet =
                    cabinets.stream()
                            .min(
                                    Comparator.comparingInt(P::y)
                                            .thenComparingInt(P::x)
                                            .thenComparingInt(P::z))
                            .orElseThrow();
            attachRewardMarker(root, cabinet);
        }
        return new Result(encode(root), custom, chests, farms, villagers, stands, reward);
    }

    private static void attachRewardMarker(Tag root, P cabinet) {
        Seq entities = new Seq(10);
        for (Object value : root.list("entities")) {
            Tag existing = ((Tag) value).tag("nbt");
            if (existing.get("Tags") instanceof Seq tags && tags.contains(REWARD_MARKER)) continue;
            entities.add(value);
        }
        Seq pos = new Seq(6);
        pos.addAll(List.of(cabinet.x + .5, cabinet.y + .5, cabinet.z + .5));
        Seq blockPos = new Seq(3);
        blockPos.addAll(List.of(cabinet.x, cabinet.y, cabinet.z));
        Seq tags = new Seq(8);
        tags.add(REWARD_MARKER);
        entities.add(
                tag(
                        "pos",
                        pos,
                        "blockPos",
                        blockPos,
                        "nbt",
                        tag("id", "minecraft:marker", "Tags", tags)));
        root.put("entities", entities);
    }
}
