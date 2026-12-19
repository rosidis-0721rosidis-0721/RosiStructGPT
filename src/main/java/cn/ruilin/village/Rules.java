package cn.ruilin.village;

import static cn.ruilin.village.Encounter.*;
import static cn.ruilin.village.Nbt.require;
import static cn.ruilin.village.PackStore.*;

import java.util.*;

/** Optional author-defined settings. No encounter or template is shipped. */
record Rules(
        Map<String, Integer> costs,
        Map<Point, Integer> gates,
        int hpStep,
        int damageStep,
        int regen,
        List<String> recalls,
        List<String> changes,
        List<Skill> skills,
        List<Prize> prizes,
        String skinFile,
        String wings,
        boolean pursuit) {
    enum Skill {
        RING,
        CROSS,
        GATHER,
        OUTER,
        CENTER
    }

    record Prize(String type, int min, int max, int from, int until, double chance) {}

    static void validateFields(Map<String, Object> cfg) {
        fields(
                cfg,
                "name appearance skin mode dialogue reply max-revivals start-lines defeat-lines"
                    + " accept decline countdown reset-seconds radius below above core health"
                    + " damage interval-ticks cost amount reward quantity costs unlock-after"
                    + " health-step damage-step regen recall-lines phase-lines skills bonus-drops"
                    + " skin-file wing-model pursuit");
    }

    static void item(String name) {
        require(
                name.matches("[A-Z0-9_]+")
                        && !name.equals("AIR")
                        && !name.contains("BANNER_PATTERN"),
                "Invalid item " + name);
        ContentPacks.known(org.bukkit.inventory.ItemType.class, name);
    }

    static List<?> rows(Map<String, Object> c, String key, int max) {
        var raw = c.getOrDefault(key, List.of());
        require(raw instanceof List<?> l && l.size() <= max, "Invalid " + key);
        return (List<?>) raw;
    }

    static List<String> quotes(Map<String, Object> c, String key) {
        return c.containsKey(key)
                ? Profile.lines(c.get(key)).stream().distinct().toList()
                : List.of();
    }

    static Rules parse(Map<String, Object> c, List<Point> core) {
        var costs = new TreeMap<String, Integer>();
        if (c.containsKey("costs")) {
            require(
                    !c.containsKey("cost") && !c.containsKey("amount"),
                    "Use costs or cost + amount");
            var parts = map(c.get("costs"), "costs");
            require(!parts.isEmpty() && parts.size() <= 8, "Expected 1-8 materials");
            parts.forEach(
                    (k, v) -> {
                        item(k);
                        costs.put(k, Composer.integer(v, 1, 2304, k));
                    });
        }
        var gates = new HashMap<Point, Integer>();
        if (c.containsKey("unlock-after")) {
            var order = rows(c, "unlock-after", 64);
            int limit = Profile.num(c, "max-revivals", 0, -1, Integer.MAX_VALUE);
            require(
                    !core.isEmpty() && limit >= 0 && order.size() == core.size(),
                    "One threshold per core with a finite revival limit");
            for (int i = 0; i < order.size(); i++) {
                int n =
                        Composer.integer(
                                order.get(i),
                                1,
                                Math.min(limit, Integer.MAX_VALUE - 1) + 1,
                                "unlock-after");
                var q = core.get(i);
                for (int j = 0; j < 4; j++) {
                    var old = gates.put(q, n);
                    require(old == null || old == n, "Conflicting rotated chest thresholds");
                    q = new Point(-q.z(), q.y(), q.x());
                }
            }
        }
        List<Skill> skills = new ArrayList<>();
        for (var k : rows(c, "skills", 8)) skills.add(Skill.valueOf(string(k, "skill")));
        List<Prize> drops = new ArrayList<>();
        for (var obj : rows(c, "bonus-drops", 16)) {
            var r = map(obj, "bonus-drops");
            fields(r, "item min max from until chance");
            String type = string(r.get("item"), "item");
            item(type);
            int min = Profile.num(r, "min", 1, 1, 64), max = Profile.num(r, "max", min, min, 64);
            int from = Profile.num(r, "from", 1, 1, Integer.MAX_VALUE),
                    until = Profile.num(r, "until", Integer.MAX_VALUE, from, Integer.MAX_VALUE);
            double chance = ((Number) r.getOrDefault("chance", 1)).doubleValue();
            require(chance >= 0 && chance <= 1, "Invalid chance");
            drops.add(new Prize(type, min, max, from, until, chance));
        }
        String file = Profile.text(c, "skin-file", ""), wing = Profile.text(c, "wing-model", "");
        require(
                file.matches("[a-z0-9_-]{0,64}")
                        && (wing.isEmpty() || wing.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")),
                "Invalid visual settings");
        require(
                (file.isEmpty() && wing.isEmpty()) || "MANNEQUIN".equals(c.get("appearance")),
                "Visuals require MANNEQUIN");
        require(!c.containsKey("pursuit") || c.get("pursuit") instanceof Boolean, "pursuit must be true or false");
        return new Rules(
                Collections.unmodifiableMap(costs),
                Map.copyOf(gates),
                Profile.num(c, "health-step", 0, 0, 1024),
                Profile.num(c, "damage-step", 0, 0, 100),
                Profile.num(c, "regen", 0, 0, 50),
                quotes(c, "recall-lines"),
                quotes(c, "phase-lines"),
                List.copyOf(skills),
                List.copyOf(drops),
                file,
                wing, Boolean.TRUE.equals(c.get("pursuit")));
    }

    static int scale(int base, int step, long revivals, int cap) {
        return (int) Math.min(cap, base + Math.min(revivals, (long) cap) * step);
    }

    static int stage(double hp, int max) {
        return hp * 4 <= max ? 4 : hp * 2 <= max ? 3 : hp * 4 <= max * 3 ? 2 : 1;
    }

    static boolean hits(Skill k, double dx, double dz, double radius) {
        double d = dx * dx + dz * dz;
        return switch (k) {
            case CROSS -> Math.min(Math.abs(dx), Math.abs(dz)) <= 1.1;
            case RING -> d >= radius * radius * .16 && d <= radius * radius * .64;
            case GATHER -> d > radius * radius * .16;
            case OUTER -> d > radius * radius * .49;
            case CENTER -> d < radius * radius * .36;
        };
    }
}
