package cn.ruilin.village;

import static cn.ruilin.village.Nbt.require;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Pure configuration, participant/transition rules and durable scene coordinates. */
final class Encounter {
    enum Mode {
        PUBLIC,
        SOLO,
        JOIN
    }

    enum Phase {
        WAITING,
        COUNTDOWN,
        ACTIVE,
        CLEARED
    }

    record Point(int x, int y, int z) {
        static Point parse(String value) {
            var p = value.trim().split("\\s+");
            require(p.length == 3, "坐标格式为 x y z");
            return new Point(
                    Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        }

        Point plus(Point o) {
            return new Point(x + o.x, y + o.y, z + o.z);
        }

        String text() {
            return x + " " + y + " " + z;
        }
    }

    record Profile(
            String id,
            String name,
            String appearance,
            String skin,
            Mode mode,
            List<String> dialogue,
            List<String> openings,
            List<String> defeats,
            String reply,
            int maxRevivals,
            String yes,
            String no,
            int countdown,
            int reset,
            int radius,
            int below,
            int above,
            List<Point> core,
            int hp,
            int damage,
            int interval,
            String cost,
            int amount,
            String reward,
            int quantity,
            Rules rules) {
        static String text(Map<String, Object> c, String key, String def) {
            Object v = c.getOrDefault(key, def);
            require(v instanceof String && v.toString().length() <= 900, key + " 字段应为文字");
            return (String) v;
        }

        static int num(Map<String, Object> c, String k, int def, int lo, int hi) {
            return Composer.integer(c.getOrDefault(k, def), lo, hi, k);
        }

        static List<String> lines(Object value) {
            var lines = value instanceof List<?> list ? list : List.of(value);
            require(!lines.isEmpty() && lines.size() <= 8, "对话字段需要 1 到 8 段文字");
            var out = new ArrayList<String>();
            for (var line : lines) {
                require(
                        line instanceof String text && !text.isBlank() && text.length() <= 900,
                        "对话字段需要有效文字");
                out.add((String) line);
            }
            return List.copyOf(out);
        }

        static Profile read(String id, Map<String, Object> c) {
            require((id.matches("[a-z0-9_]{1,32}") || id.matches(PackStore.ID)), "无效模板名称 " + id);
            String appearance = text(c, "appearance", "HUSK");
            require(
                    Set.of(
                                    "HUSK",
                                    "WITHER_SKELETON",
                                    "SKELETON",
                                    "VINDICATOR",
                                    "MANNEQUIN",
                                    "PILLAGER",
                                    "ZOMBIE")
                            .contains(appearance),
                    "不支持的外观 " + appearance);
            String skin = text(c, "skin", "");
            require(skin.matches("[a-zA-Z0-9_]{0,16}"), "skin 名称无效");
            int r = num(c, "radius", 10, 2, 48),
                    b = num(c, "below", 3, 0, 48),
                    a = num(c, "above", 8, 2, 64);
            var core = new ArrayList<Point>();
            Object raw = c.getOrDefault("core", List.of());
            require(raw instanceof List<?> && ((List<?>) raw).size() <= 64, "core 应为坐标列表");
            for (Object v : (List<?>) raw) {
                Point p = Point.parse(v.toString());
                require(
                        p.x >= -r && p.x <= r && p.z >= -r && p.z <= r && p.y >= -b && p.y <= a,
                        "核心箱在场地外 " + p);
                core.add(p);
            }
            return new Profile(
                    id,
                    text(c, "name", "守望者"),
                    appearance,
                    skin,
                    Mode.valueOf(text(c, "mode", "PUBLIC")),
                    lines(c.getOrDefault("dialogue", "准备开启挑战吗？")),
                    c.containsKey("start-lines")
                            ? lines(c.get("start-lines")).stream().distinct().toList()
                            : List.of(),
                    c.containsKey("defeat-lines")
                            ? lines(c.get("defeat-lines")).stream().distinct().toList()
                            : List.of(),
                    text(c, "reply", "好，{player}。准备迎战！"),
                    num(c, "max-revivals", 0, -1, Integer.MAX_VALUE),
                    text(c, "accept", "接受挑战"),
                    text(c, "decline", "暂时离开"),
                    num(c, "countdown", 5, 1, 60),
                    num(c, "reset-seconds", 30, 1, 600),
                    r,
                    b,
                    a,
                    List.copyOf(core),
                    num(c, "health", 180, 1, 1024),
                    num(c, "damage", 9, 1, 100),
                    num(c, "interval-ticks", 40, 10, 400),
                    text(c, "cost", "ECHO_SHARD"),
                    num(c, "amount", 1, 1, 64),
                    text(c, "reward", "DIAMOND"),
                    num(c, "quantity", 2, 1, 64),
                    Rules.parse(c, core));
        }
    }

    static final class Round {
        final Mode mode;
        final Set<UUID> party = ConcurrentHashMap.newKeySet();
        volatile Phase phase;
        volatile int epoch;
        int remaining;
        long emptySince = -1;

        Round(Mode mode, boolean cleared) {
            this.mode = mode;
            phase = cleared ? Phase.CLEARED : Phase.WAITING;
        }

        synchronized boolean confirm(UUID player, int token, int seconds) {
            if (token != epoch || phase == Phase.CLEARED) return false;
            if (phase == Phase.WAITING) {
                party.clear();
                party.add(player);
                remaining = seconds * 20;
                emptySince = -1;
                phase = Phase.COUNTDOWN;
                return true;
            }
            return mode == Mode.JOIN && party.add(player);
        }

        boolean eligible(UUID id) {
            return mode == Mode.PUBLIC || party.contains(id);
        }

        boolean allowed(UUID id) {
            return phase == Phase.ACTIVE && eligible(id);
        }

        synchronized void tick(int ticks, boolean present, long now, int timeout) {
            if (phase == Phase.CLEARED || phase == Phase.WAITING) return;
            if (present) emptySince = -1;
            else if (emptySince < 0) emptySince = now;
            else if (now - emptySince >= timeout * 1000L) {
                reset(false);
                return;
            }
            if (phase == Phase.COUNTDOWN && (remaining -= ticks) <= 0) phase = Phase.ACTIVE;
        }

        synchronized void reset(boolean cleared) {
            epoch++;
            phase = cleared ? Phase.CLEARED : Phase.WAITING;
            party.clear();
            emptySince = -1;
            remaining = 0;
        }
    }

    // A prompt is personal, single-use and associated with a specific actor and round.
    record Prompt(UUID code, UUID owner, Encounter arena, UUID actor, int epoch, long expires) {
        static Prompt issue(UUID owner, Encounter arena, UUID actor, long now) {
            return new Prompt(
                    UUID.randomUUID(), owner, arena, actor, arena.round.epoch, now + 30_000L);
        }

        boolean valid(String answer, UUID user, Encounter site, UUID target, long now) {
            return owner.equals(user)
                    && arena == site
                    && actor.equals(target)
                    && epoch == site.round.epoch
                    && code.toString().equals(answer)
                    && now < expires
                    && site.locked();
        }
    }

    boolean hears(UUID speaker, UUID viewer, UUID viewerWorld, Point location) {
        return world.equals(viewerWorld)
                && contains(location.x, location.y, location.z)
                && (cfg.mode != Mode.SOLO || viewer.equals(speaker));
    }

    private String lastStart, lastDefeat;

    synchronized String chooseLine(boolean victory) {
        var pool = new ArrayList<>(victory ? cfg.defeats() : cfg.openings());
        if (pool.isEmpty()) return "";
        if (pool.size() > 1) pool.remove(victory ? lastDefeat : lastStart);
        String line =
                pool.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(pool.size()));
        if (victory) lastDefeat = line;
        else lastStart = line;
        return line;
    }

    private final Map<String, Integer> paid = new TreeMap<>();
    private final Map<String, String> previous = new HashMap<>();

    synchronized String draw(String key, List<String> lines) {
        if (lines.isEmpty()) return "";
        var pool = new ArrayList<>(lines);
        if (pool.size() > 1) pool.remove(previous.get(key));
        var result =
                pool.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(pool.size()));
        previous.put(key, result);
        return result;
    }

    int health(boolean next) {
        return Rules.scale(cfg.hp(), cfg.rules().hpStep(), used() + (next ? 1 : 0), 1024);
    }

    int damage() {
        return Rules.scale(cfg.damage(), cfg.rules().damageStep(), used(), 100);
    }

    synchronized long wins() {
        return used() + (locked() ? 0 : 1);
    }

    synchronized boolean protect() {
        return locked() || (!cfg.rules().gates().isEmpty() && canRecall());
    }

    synchronized boolean sealed(Point p) {
        if (!protect()) return false;
        var q = new Point(p.x() - center.x(), p.y() - center.y(), p.z() - center.z());
        var threshold = cfg.rules().gates().get(q);
        return threshold != null ? wins() < threshold : core.contains(p) && locked();
    }

    synchronized int take(String key, int count) {
        if (!canRecall() || count <= 0) return 0;
        return Math.max(
                0,
                Math.min(
                        count,
                        cfg.rules().costs().getOrDefault(key, 0) - paid.getOrDefault(key, 0)));
    }

    synchronized boolean completes(String key, int add) {
        for (var it : cfg.rules().costs().entrySet())
            if (paid.getOrDefault(it.getKey(), 0) + (it.getKey().equals(key) ? add : 0)
                    != it.getValue()) return false;
        return true;
    }

    synchronized String progress() {
        var s = new StringJoiner(" · ");
        cfg.rules().costs().forEach((k, v) -> s.add(k + " " + paid.getOrDefault(k, 0) + "/" + v));
        return s.toString();
    }

    synchronized void deposit(Path dir, String key, int n) throws IOException {
        require(n > 0 && take(key, n) == n, "Invalid contribution");
        var backup = new TreeMap<>(paid);
        try {
            if (completes(key, n)) {
                paid.clear();
                require(recordRecall(dir), "Recall unavailable");
            } else {
                paid.merge(key, n, Integer::sum);
                save(dir, true);
            }
        } catch (IOException | RuntimeException ex) {
            paid.clear();
            paid.putAll(backup);
            throw ex;
        }
    }

    private volatile long revivals;
    private volatile Integer override;

    int limit() {
        Integer explicit = override;
        return explicit == null ? cfg.maxRevivals : explicit;
    }

    long used() {
        return revivals;
    }

    long remaining() {
        int limit = limit();
        return limit < 0 ? -1L : Math.max(0L, limit - revivals);
    }

    boolean canRecall() {
        return !locked() && remaining() != 0;
    }

    String quota() {
        return "已复召 "
                + used()
                + " 次 · "
                + (limit() < 0
                        ? "不限次数"
                        : limit() == 0 ? "不可复召" : "剩余 " + remaining() + " / " + limit() + " 次");
    }

    String source() {
        return override == null ? "模板" : "本场地";
    }

    synchronized void setLimit(Path dir, Integer value) throws IOException {
        require(value == null || value >= -1, "上限须为 -1、0 或正整数");
        require(
                cfg.rules().gates().isEmpty() && paid.isEmpty(),
                "Cannot change a staged limit or an active payment");
        Integer old = override;
        override = value;
        try {
            save(dir, !locked());
        } catch (IOException | RuntimeException ex) {
            override = old;
            throw ex;
        }
    }

    // Call under the same lock as spawn and payment. A failed write must leave a cleared site
    // intact.
    synchronized boolean recordRecall(Path dir) throws IOException {
        if (!canRecall()) return false;
        revivals = Math.addExact(revivals, 1L);
        try {
            save(dir, false);
        } catch (IOException | RuntimeException ex) {
            revivals--;
            throw ex;
        }
        round.reset(false);
        return true;
    }

    final UUID world;
    final Point center;
    final Profile cfg;
    final int radius, below, above;
    final Set<Point> core = ConcurrentHashMap.newKeySet();
    final Round round;

    Encounter(UUID world, Point center, Profile cfg) {
        this(world, center, cfg, cfg.radius, cfg.below, cfg.above, false);
        cfg.core.forEach(offset -> core.add(center.plus(offset)));
    }

    private Encounter(
            UUID world,
            Point center,
            Profile cfg,
            int radius,
            int below,
            int above,
            boolean cleared) {
        this.world = world;
        this.center = center;
        this.cfg = cfg;
        this.radius = radius;
        this.below = below;
        this.above = above;
        round = new Round(cfg.mode, cleared);
    }

    boolean contains(int x, int y, int z) {
        return Math.abs((long) x - center.x) <= radius
                && Math.abs((long) z - center.z) <= radius
                && y >= center.y - below
                && y <= center.y + above;
    }

    boolean overlaps(Encounter b) {
        return world.equals(b.world)
                && Math.abs((long) center.x - b.center.x) <= radius + b.radius
                && Math.abs((long) center.z - b.center.z) <= radius + b.radius
                && center.y + above >= b.center.y - b.below
                && b.center.y + b.above >= center.y - below;
    }

    boolean locked() {
        return round.phase != Phase.CLEARED;
    }

    String key() {
        return world + "_" + center.text().replace(' ', '_');
    }

    Path file(Path dir) {
        return dir.resolve(key() + ".properties");
    }

    synchronized void save(Path dir, boolean cleared) throws IOException {
        Properties p = new Properties();
        paid.forEach((k, v) -> p.setProperty("paid." + k, v.toString()));
        p.setProperty("world", world.toString());
        p.setProperty("center", center.text());
        p.setProperty("profile", cfg.id);
        p.setProperty("cleared", Boolean.toString(cleared));
        p.setProperty("revivals", Long.toString(revivals));
        if (override != null) p.setProperty("max-revivals", Integer.toString(override));
        p.setProperty("bounds", new Point(radius, below, above).text());
        p.setProperty("core", String.join(",", core.stream().map(Point::text).sorted().toList()));
        Path tmp = Files.createTempFile(dir, ".arena-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                p.store(writer, "RosiStructGPT");
            }
            try {
                Files.move(
                        tmp,
                        file(dir),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, file(dir), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static Encounter load(Path path, Map<String, Profile> profiles) throws IOException {
        Properties p = new Properties();
        try (var reader = Files.newBufferedReader(path)) {
            p.load(reader);
        }
        Profile cfg =
                Objects.requireNonNull(
                        profiles.get(p.getProperty("profile")), "缺失模板 " + p.getProperty("profile"));
        Point b = Point.parse(p.getProperty("bounds"));
        require(b.x >= 2 && b.x <= 48 && b.y >= 0 && b.y <= 48 && b.z >= 2 && b.z <= 64, "无效场地范围");
        Encounter result =
                new Encounter(
                        UUID.fromString(p.getProperty("world")),
                        Point.parse(p.getProperty("center")),
                        cfg,
                        b.x,
                        b.y,
                        b.z,
                        "true".equals(p.getProperty("cleared")));
        for (String key : p.stringPropertyNames())
            if (key.startsWith("paid.")) {
                int n = Integer.parseInt(p.getProperty(key));
                String item = key.substring(5);
                require(
                        n > 0 && n <= cfg.rules().costs().getOrDefault(item, 0),
                        "Saved payments conflict with profile " + cfg.id());
                result.paid.put(item, n);
            }
        require(
                result.paid.isEmpty() || !result.completes("", 0),
                "Saved payments require previous recipe");
        result.revivals = Long.parseLong(p.getProperty("revivals", "0"));
        require(result.revivals >= 0, "复召次数不可为负数");
        if (p.containsKey("max-revivals")) {
            result.override = Integer.valueOf(p.getProperty("max-revivals"));
            require(result.override >= -1, "无效复召上限");
        }
        require(result.file(path.getParent()).equals(path), "场地文件名与中心不符");
        for (String s : p.getProperty("core", "").split(","))
            if (!s.isBlank()) result.core.add(Point.parse(s));
        return result;
    }
}
