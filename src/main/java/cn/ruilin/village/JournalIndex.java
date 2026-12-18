package cn.ruilin.village;

import java.util.*;

/**
 * An immutable local catalog of successfully registered inputs. No paths, templates or coordinates.
 */
final class JournalIndex {
    private final Map<String, Map<String, String>> rows = new LinkedHashMap<>();

    void house(
            String id,
            Map<String, Object> settings,
            boolean independent,
            boolean chest,
            int weight) {
        if (Boolean.FALSE.equals(settings.get("codex"))) return;
        var row = new LinkedHashMap<String, String>();
        row.put("name", id);
        row.put("section", "overworld");
        row.put("where", "平原 / Plains");
        row.put(
                "rules",
                "住宅池权重 / Village pool weight "
                        + weight
                        + (independent ? " · 独立生成 / Standalone" : " · 仅村庄 / Village only"));
        if (independent) row.put("key", "ruilin:plains_" + id);
        if (chest) row.put("chest", "ruilin:chests/plains_" + id);
        for (String key : List.of("name", "rules", "where", "story", "loot", "secret")) {
            if (settings.get("codex-" + key) instanceof String value && !value.isBlank())
                row.put(key, value);
        }
        rows.put("house:" + id, Map.copyOf(row));
    }

    void module(String path, byte[] bytes, Composer.Reader reader) {
        String marker = "/worldgen/structure/";
        int i = path.indexOf(marker);
        if (i < 6 || !path.startsWith("data/") || !path.endsWith(".json")) return;
        String key =
                path.substring(5, i) + ":" + path.substring(i + marker.length(), path.length() - 5);
        String where = "";
        try {
            Object biomes =
                    reader.load(new String(bytes, java.nio.charset.StandardCharsets.UTF_8))
                            .get("biomes");
            if (biomes instanceof String || biomes instanceof List<?>)
                where = String.valueOf(biomes);
        } catch (Exception ignored) {
            /* Registration remains independent of optional metadata. */
        }
        String section =
                switch (where) {
                    case "#minecraft:is_overworld", "minecraft:plains", "[minecraft:plains]" ->
                            "overworld";
                    case "#minecraft:is_end", "minecraft:the_end", "[minecraft:the_end]" -> "end";
                    case "#minecraft:is_nether",
                            "minecraft:nether_wastes",
                            "[minecraft:nether_wastes]" ->
                            "nether";
                    default -> "special";
                };
        rows.put(key, Map.of("name", key, "key", key, "where", where, "section", section));
    }

    Map<String, Map<String, String>> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(rows));
    }
}
