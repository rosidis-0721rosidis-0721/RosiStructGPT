package cn.ruilin.village;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings({"UnstableApiUsage", "deprecation"})
public final class Villages extends JavaPlugin {
    private volatile ChallengeService encounters;
    private volatile java.util.Map<String, java.util.Map<String, String>> journal =
            java.util.Map.of();

    public java.util.Map<String, java.util.Map<String, String>> codexEntries() {
        return journal;
    }

    public java.util.Map<String, String> codexBoss(org.bukkit.entity.LivingEntity actor) {
        var service = encounters;
        return service == null || !org.bukkit.Bukkit.isOwnedByCurrentRegion(actor)
                ? java.util.Map.of()
                : service.identify(actor.getUniqueId());
    }

    public String codexJournalV1() {
        return encounters == null
                ? "structures: {}\nbosses: {}\n"
                : VillageBootstrap.output.content().journal();
    }

    public java.util.Map<String, String> contentVersionsV1() {
        var versions = new java.util.TreeMap<String, String>();
        if (encounters != null)
            VillageBootstrap.output
                    .content()
                    .sources
                    .forEach((id, v) -> versions.put(id, v.version()));
        return java.util.Collections.unmodifiableMap(versions);
    }

    private List<String> report = List.of();

    @Override
    public void onEnable() {
        var result = new ArrayList<String>();
        try {
            var boot = VillageBootstrap.output;
            if (VillageBootstrap.problem != null || boot == null) {
                throw new IllegalStateException(VillageBootstrap.problem);
            }
            result.add("Minecraft " + getServer().getMinecraftVersion() + " · plugins/rosidis/");
            if (boot.craftEngine()) enableCraftEngine(boot, result);
            if (boot.hasData()) {
                var pack = getServer().getDatapackManager().getPack(VillageBootstrap.packName);
                Nbt.require(
                        pack != null && pack.isEnabled(),
                        "未启用数据包 / Pack inactive " + VillageBootstrap.packName);
                result.add("已加载 / Loaded " + VillageBootstrap.packName);
            } else {
                result.add("就绪，暂无启用的结构 / Ready. No structures are enabled.");
            }
            result.addAll(boot.summary());
            journal = boot.journal();
            result.add("本地图鉴条目 / Local journal entries " + journal.size());
            try {
                var service = new ChallengeService(this, boot.file().getParent());
                result.add(service.start());
                encounters = service;
                try {
                    boot.content().commit();
                } catch (java.io.IOException io) {
                    getLogger().warning("快照写入失败 / Snapshot failed " + io.getMessage());
                } finally {
                    boot.content().releaseBinaries();
                }
            } catch (Exception | LinkageError failure) {
                getLogger()
                        .log(
                                java.util.logging.Level.SEVERE,
                                "交互模块未启用 / Encounters unavailable",
                                failure);
                result.add("请检查场地配置 / Check encounters.yml and saved sites");
            }
            result.forEach(getLogger()::info);
        } catch (Exception | LinkageError failure) {
            String message = "自检失败 / Startup check failed · " + failure.getMessage();
            result.add(message);
            getLogger().severe(message);
        }
        report = List.copyOf(result);
        registerCommand(
                "rosistructgpt",
                List.of("rlvillage"),
                new BasicCommand() {
                    @Override
                    public boolean canUse(CommandSender sender) {
                        return sender.isOp()
                                || sender.hasPermission("rosistructgpt.arena.admin")
                                || sender.hasPermission("rosistructgpt.status")
                                || sender.hasPermission("ruilinvillages.status");
                    }

                    @Override
                    public void execute(CommandSourceStack source, String[] args) {
                        CommandSender sender = source.getSender();
                        if (!canUse(sender)) return;
                        if (args.length > 0 && args[0].equalsIgnoreCase("packs")) {
                            var boot = VillageBootstrap.output;
                            if (boot == null || encounters == null) {
                                sender.sendMessage("内容包未就绪 / Packs unavailable");
                                return;
                            }
                            sender.sendMessage(
                                    "Format 1 + 2 · "
                                            + contentVersionsV1()
                                            + " · "
                                            + (boot.content().recovered
                                                    ? "已回退 / Fallback"
                                                    : "当前配置 / Current"));
                            boot.content().reports.forEach(sender::sendMessage);
                            return;
                        }
                        if (args.length > 0 && args[0].equalsIgnoreCase("arena")) {
                            if (encounters != null && sender instanceof org.bukkit.entity.Player p)
                                encounters.command(p, args);
                            else
                                sender.sendMessage(
                                        "请在游戏内使用已启用的交互模块 / Use in game with encounters enabled.");
                            return;
                        }
                        for (String line : report)
                            sender.sendMessage("[" + Composer.PLUGIN_NAME + "] " + line);
                    }
                });
    }

    private void enableCraftEngine(Composer.Output boot, List<String> result) throws Exception {
        var ce = getServer().getPluginManager().getPlugin("CraftEngine");
        Nbt.require(ce != null && ce.isEnabled(), "请启用 CraftEngine / Enable CraftEngine");
        String version = ce.getPluginMeta().getVersion();
        result.add("CraftEngine " + version + " · 目标版本 / Target 26.9.2");
        if (!boot.used().isEmpty()) {
            var composer =
                    new Composer(
                            boot.file().getParent(),
                            VillageBootstrap::parse,
                            getClass().getClassLoader());
            var current = composer.current();
            for (var state : boot.used().entrySet()) {
                Nbt.require(
                        state.getValue().equals(current.get(state.getKey())),
                        "CE 编号已变更，请重启 / CE mapping changed. Restart the server. " + state.getKey());
            }
        }
        getServer().getPluginManager().registerEvents(new CabinetRewards(this), this);
    }
}
