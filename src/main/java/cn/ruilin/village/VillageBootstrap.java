package cn.ruilin.village;

import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.datapack.DatapackRegistrar;
import io.papermc.paper.plugin.bootstrap.*;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Prepare a single immutable snapshot. Re-discover on each Paper lifecycle event. */
@SuppressWarnings("UnstableApiUsage")
public final class VillageBootstrap implements PluginBootstrap {
    static volatile String problem = "尚未收到世界生成配置加载事件";
    static volatile String packName;
    static volatile Composer.Output output;
    private Composer composer;
    private boolean attempted;

    static Map<String, Object> parse(String text) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setCodePointLimit(8 * 1024 * 1024);
        Object data = new Yaml(new SafeConstructor(options)).load(text);
        if (!(data instanceof Map<?, ?> map)) throw new IllegalArgumentException("需要键值配置");
        Map<String, Object> fields = new LinkedHashMap<>();
        map.forEach((key, value) -> fields.put((String) key, value));
        return fields;
    }

    @Override
    public void bootstrap(BootstrapContext ctx) {
        try {
            String mc = ServerBuildInfo.buildInfo().minecraftVersionId();
            Nbt.require(mc.equals("1.21.11"), "当前 MC " + mc + "，本版本仅适配 1.21.11");
            composer =
                    new Composer(
                            Composer.configurationDirectory(ctx.getDataDirectory()),
                            VillageBootstrap::parse,
                            ctx.getClass().getClassLoader());
            ctx.getLifecycleManager()
                    .registerEventHandler(
                            LifecycleEvents.DATAPACK_DISCOVERY, e -> register(e.registrar()));
        } catch (Exception | LinkageError ex) {
            fail(ex);
        }
    }

    private synchronized void register(DatapackRegistrar registry) {
        try {
            if (!attempted) {
                attempted = true;
                output = composer.generate();
            }
            if (output == null) return;
            if (!output.hasData()) {
                problem = null;
                return;
            }
            if (output.usesVillagePool()) rejectConflict(registry.getDiscoveredPacks().keySet());
            var discovered =
                    registry.discoverPack(
                            output.file(), "plains", c -> c.autoEnableOnServerStart(true));
            Nbt.require(discovered != null, "核心未能识别 generated.zip");
            packName = discovered.getName();
            problem = null;
        } catch (Exception | LinkageError ex) {
            fail(ex);
        }
    }

    // Best effort for ordinary local worlds. No alteration of other packs.
    static void rejectConflict(Set<String> names) throws IOException {
        Path base = Path.of("server.properties");
        String world = "world";
        if (Files.isRegularFile(base)) {
            Properties p = new Properties();
            try (var in = Files.newInputStream(base)) {
                p.load(in);
            }
            world = p.getProperty("level-name", world);
        }
        Path root = Path.of(world).toAbsolutePath().normalize().resolve("datapacks");
        for (String name : names) {
            if (!name.startsWith("file/")) continue;
            String file = name.substring(5);
            if (file.isBlank() || file.contains("/") || file.contains("\\")) continue;
            Path p = root.resolve(file).normalize();
            if (!root.equals(p.getParent())) continue;
            boolean conflict = false;
            if (Files.isDirectory(p)) {
                conflict = Files.isRegularFile(p.resolve(Composer.POOL));
            } else if (Files.isRegularFile(p) && file.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                try (var zip = new ZipFile(p.toFile())) {
                    conflict = zip.getEntry(Composer.POOL) != null;
                }
            }
            Nbt.require(!conflict, "检测到重复的平原住宅池 " + name + "，请核对同路径的生成配置");
        }
    }

    private static void fail(Throwable t) {
        problem = t.getClass().getSimpleName() + " " + t.getMessage();
        System.getLogger(Composer.PLUGIN_NAME)
                .log(
                        System.Logger.Level.ERROR,
                        "[" + Composer.PLUGIN_NAME + "] 结构注册失败 / Registration failed · " + problem,
                        t);
    }
}
