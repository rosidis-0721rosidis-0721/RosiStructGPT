package cn.ruilin.village;

import static cn.ruilin.village.Nbt.require;

import org.yaml.snakeyaml.Yaml;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Inert, bounded inputs only. Archive entries are never extracted into the filesystem. */
final class PackStore {
    static final int MB = 1024 * 1024, TOTAL = 64 * MB;
    static final String ID = "[a-z][a-z0-9_]{0,31}:[a-z][a-z0-9_]{0,31}";
    static final String ENTRY =
            "pack[.]yml|templates/[a-z][a-z0-9_]{0,47}[.]nbt|data/[a-z][a-z0-9_]{0,31}/(?:structure/(?:[a-z0-9_]+/){0,5}[a-z0-9_]+[.]nbt|(?:worldgen/(?:structure|structure_set|template_pool)|loot_table/chests)/(?:[a-z0-9_]+/){0,5}[a-z0-9_]+[.]json)";

    private static boolean directory(String key) {
        return key.equals("templates") || key.matches("data(?:/[a-z0-9_]+){0,9}");
    }

    final Path home, inbox, overrides, state;

    PackStore(Path home) {
        this.home = home;
        inbox = home.resolve("packs");
        overrides = home.resolve("overrides");
        state = home.resolve("pack-state");
    }

    static void folder(Path path) throws IOException {
        Files.createDirectories(path);
        require(Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS), "目录不能是链接 " + path);
    }

    static Map<String, Object> map(Object obj, String label) {
        require(obj instanceof Map<?, ?>, label + " 必须是映射");
        var out = new LinkedHashMap<String, Object>();
        ((Map<?, ?>) obj)
                .forEach(
                        (k, v) -> {
                            require(k instanceof String && v != null, label + " 键和值无效");
                            out.put((String) k, v);
                        });
        return out;
    }

    static String string(Object v, String key) {
        require(v instanceof String s && !s.isBlank() && s.length() <= 1600, key + " 需要有效文本");
        return (String) v;
    }

    static int[] version(String v) {
        require(v.matches("(0|[1-9][0-9]{0,5})([.](0|[1-9][0-9]{0,5})){2}"), "版本应为 x.y.z，收到 " + v);
        return Arrays.stream(v.split("[.]")).mapToInt(Integer::parseInt).toArray();
    }

    static boolean meets(String actual, String min) {
        return Arrays.compare(version(actual), version(min)) >= 0;
    }

    static void fields(Map<String, Object> m, String allowed) {
        Set<String> ok = Set.of(allowed.split(" "));
        for (String k : m.keySet()) require(ok.contains(k), "不支持的字段 " + k);
    }

    static void merge(Map<String, Object> base, Map<String, Object> patch) {
        for (var e : patch.entrySet()) {
            String k = e.getKey();
            require(!k.equals("id") || e.getValue() instanceof Map, "覆盖文件不能更改 ID");
            require(base.containsKey(k), "覆盖字段已不存在 " + k);
            if (e.getValue() instanceof Map) {
                var sub = map(base.get(k), k);
                merge(sub, map(e.getValue(), k));
                base.put(k, sub);
            } else {
                require(!(base.get(k) instanceof Map), "禁止覆盖整个映射 " + k);
                base.put(k, e.getValue());
            }
        }
    }

    record Source(
            String id, String version, Map<String, Object> manifest, Map<String, byte[]> files) {}

    private int total;

    private void add(Map<String, byte[]> out, String key, InputStream in) throws IOException {
        require(key.matches(ENTRY) && out.size() < 129 && !out.containsKey(key), "非法或重复文件 " + key);
        int max = key.endsWith(".yml") ? 262144 : 8 * MB;
        byte[] data = in.readNBytes(max + 1);
        require(data.length <= max && (total += data.length) <= TOTAL, "包文件超限 " + key);
        out.put(key, data);
    }

    private Map<String, byte[]> read(Path path) throws IOException {
        require(!Files.isSymbolicLink(path), "不允许符号链接");
        var contents = new TreeMap<String, byte[]>();
        if (Files.isDirectory(path)) {
            try (var stream = Files.walk(path, 12)) {
                var paths = stream.limit(257).toList();
                require(paths.size() <= 256, "目录条目超限");
                for (Path file : paths) {
                    if (file.equals(path)) continue;
                    String name = path.relativize(file).toString().replace(File.separatorChar, '/');
                    if (directory(name) && Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS))
                        continue;
                    require(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS), "非法文件 " + name);
                    try (var in = Files.newInputStream(file)) {
                        add(contents, name, in);
                    }
                }
            }
        } else {
            require(
                    path.toString().endsWith(".zip")
                            && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                            && Files.size(path) <= TOTAL,
                    "只接受目录或 ZIP");
            try (var archive = new ZipFile(path.toFile())) {
                require(archive.size() <= 256, "ZIP 文件数量超限");
                for (var e : Collections.list(archive.entries())) {
                    if (e.isDirectory()
                            && directory(e.getName().substring(0, e.getName().length() - 1)))
                        continue;
                    try (var in = archive.getInputStream(e)) {
                        add(contents, e.getName(), in);
                    }
                }
            }
        }
        return contents;
    }

    Source parse(Map<String, byte[]> files, boolean patch) throws Exception {
        require(files.containsKey("pack.yml"), "包根目录缺少 pack.yml");
        var m = VillageBootstrap.parse(new String(files.get("pack.yml"), StandardCharsets.UTF_8));
        fields(m, "format id version authors license requires structures");
        require(
                Integer.valueOf(1).equals(m.get("format"))
                        || Integer.valueOf(2).equals(m.get("format")),
                "只支持格式 1、2");
        String id = string(m.get("id"), "id"), v = string(m.get("version"), "version");
        require(
                id.matches(ID)
                        && !Set.of("minecraft", "ruilin", "rosistructgpt")
                                .contains(id.split(":")[0]),
                "无效或保留 ID " + id);
        version(v);
        String base =
                Integer.valueOf(2).equals(m.get("format"))
                        ? "data/" + id.split(":")[0] + "/"
                        : "templates/";
        require(
                files.keySet().stream().allMatch(k -> k.equals("pack.yml") || k.startsWith(base)),
                "模板类型或命名空间不符 " + id);
        require(m.get("authors") instanceof List<?> a && !a.isEmpty() && a.size() <= 32, "缺少作者列表");
        for (Object a : (List<?>) m.get("authors")) string(a, "authors");
        string(m.get("license"), "license");
        if (patch) {
            Path file = overrides.resolve(id.replace(':', '.') + ".yml");
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                require(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS), "覆盖文件无效 " + file);
                var update =
                        VillageBootstrap.parse(
                                new String(Composer.bytes(file, 262144), StandardCharsets.UTF_8));
                fields(update, "structures");
                merge(m, update);
            }
            files.put("pack.yml", new Yaml().dump(m).getBytes(StandardCharsets.UTF_8));
            require(files.get("pack.yml").length <= 262144, "覆盖后配置超限");
        }
        return new Source(id, v, m, files);
    }

    static boolean legacy(Path k) {
        return Files.isDirectory(k, LinkOption.NOFOLLOW_LINKS)
                && Files.isDirectory(k.resolve("data"), LinkOption.NOFOLLOW_LINKS)
                && !Files.exists(k.resolve("pack.yml"), LinkOption.NOFOLLOW_LINKS);
    }

    Map<String, Source> readAll(boolean previous) throws Exception {
        total = 0;
        folder(inbox);
        folder(overrides);
        folder(state);
        var sources = new TreeMap<String, Source>();
        if (previous) {
            Path file = state.resolve("current.zip");
            require(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS), "没有已通过校验的版本");
            Map<String, Map<String, byte[]>> grouped = new TreeMap<>();
            try (var zip = new ZipFile(file.toFile())) {
                require(zip.size() <= 129 * 64, "快照条目过多");
                for (var item : Collections.list(zip.entries())) {
                    String[] f = item.getName().split("/", 2);
                    require(f.length == 2 && f[0].matches("[0-9]{1,2}"), "快照路径错误");
                    try (var in = zip.getInputStream(item)) {
                        add(grouped.computeIfAbsent(f[0], k -> new TreeMap<>()), f[1], in);
                    }
                }
            }
            for (var files : grouped.values()) {
                Source p = parse(files, false);
                require(sources.putIfAbsent(p.id, p) == null, "快照重复包");
            }
        } else
            try (var paths = Files.list(inbox)) {
                for (var p :
                        paths.filter(k -> !k.getFileName().toString().startsWith("."))
                                .filter(k -> !legacy(k))
                                .limit(65)
                                .toList()) {
                    try {
                        require(sources.size() < 64, "最多 64 个包");
                        Source item = parse(read(p), true);
                        require(sources.putIfAbsent(item.id, item) == null, "重复包 ID " + item.id);
                    } catch (Exception ex) {
                        throw new IOException(p.getFileName() + " / " + ex.getMessage(), ex);
                    }
                }
            }
        Set<String> done = new HashSet<>();
        for (var p : sources.values()) validate(p, sources, done, new HashSet<>());
        return sources;
    }

    private void validate(Source p, Map<String, Source> all, Set<String> done, Set<String> path)
            throws Exception {
        if (done.contains(p.id)) return;
        require(path.add(p.id), "循环依赖 " + p.id);
        var req = map(p.manifest.getOrDefault("requires", Map.of()), "requires");
        fields(req, "minecraft packs plugins");
        require("1.21.11".equals(req.getOrDefault("minecraft", "1.21.11")), p.id + " 游戏版本不符");
        for (var dep : map(req.getOrDefault("packs", Map.of()), "packs").entrySet()) {
            Source other = all.get(dep.getKey());
            require(
                    other != null && meets(other.version, string(dep.getValue(), "最低版本")),
                    p.id + " 依赖内容包 " + dep);
            validate(other, all, done, path);
        }
        for (var dep : map(req.getOrDefault("plugins", Map.of()), "plugins").entrySet()) {
            String min = string(dep.getValue(), "插件版本");
            require(pluginAvailable(dep.getKey(), min), p.id + " 缺少插件或版本不满足 " + dep);
        }
        path.remove(p.id);
        done.add(p.id);
    }

    private final Map<String, String> pluginVersions = new HashMap<>();
    private boolean inspected;

    private boolean pluginAvailable(String name, String min) throws IOException {
        if (!inspected) {
            inspected = true;
            try (var paths = Files.list(home.getParent())) {
                for (Path p :
                        paths.filter(
                                        q ->
                                                q.toString().endsWith(".jar")
                                                        && Files.isRegularFile(
                                                                q, LinkOption.NOFOLLOW_LINKS))
                                .toList()) {
                    try (var z = new ZipFile(p.toFile())) {
                        for (String path : List.of("paper-plugin.yml", "plugin.yml")) {
                            var entry = z.getEntry(path);
                            if (entry == null) continue;
                            try (var in = z.getInputStream(entry)) {
                                var meta =
                                        VillageBootstrap.parse(
                                                new String(
                                                        in.readNBytes(65536),
                                                        StandardCharsets.UTF_8));
                                pluginVersions.put(
                                        String.valueOf(meta.get("name")),
                                        String.valueOf(meta.get("version")));
                            }
                            break;
                        }
                    } catch (Exception ignored) {
                        /* unrelated or unreadable plugin */
                    }
                }
            }
        }
        var actual = pluginVersions.get(name);
        return actual != null && ("*".equals(min) || meets(actual.split("[-+]")[0], min));
    }

    static void move(Path src, Path dst) throws IOException {
        try {
            Files.move(
                    src, dst, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    void checkVersions(Map<String, Source> incoming) throws IOException {
        Path current = state.resolve("current.zip");
        if (incoming.isEmpty() || !Files.isRegularFile(current, LinkOption.NOFOLLOW_LINKS)) return;
        try (var zip = new ZipFile(current.toFile())) {
            for (var item : Collections.list(zip.entries())) {
                if (!item.getName().endsWith("/pack.yml")) continue;
                try (var in = zip.getInputStream(item)) {
                    var former =
                            VillageBootstrap.parse(
                                    new String(in.readNBytes(262144), StandardCharsets.UTF_8));
                    Source candidate = incoming.get(former.get("id"));
                    if (candidate != null)
                        require(
                                meets(candidate.version(), (String) former.get("version")),
                                "拒绝降级 "
                                        + candidate.id()
                                        + " "
                                        + former.get("version")
                                        + " -> "
                                        + candidate.version());
                }
            }
        } catch (ZipException broken) {
            System.getLogger("RosiStructGPT").log(System.Logger.Level.WARNING, "快照损坏，改用重新校验的内容包");
        }
    }

    void commit(Map<String, Source> sources) throws IOException {
        Path target = state.resolve("current.zip"), prev = state.resolve("previous.zip");
        Path tmp = Files.createTempFile(state, ".candidate-", ".zip");
        try {
            try (var out = new ZipOutputStream(Files.newOutputStream(tmp))) {
                int n = 0;
                for (var p : sources.values()) {
                    for (var f : p.files.entrySet())
                        Composer.put(out, n + "/" + f.getKey(), f.getValue());
                    n++;
                }
            }
            if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.mismatch(tmp, target) == -1) return;
                Path backup = Files.createTempFile(state, ".backup-", ".zip");
                try {
                    Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
                    move(backup, prev);
                } finally {
                    Files.deleteIfExists(backup);
                }
            }
            move(tmp, target);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
