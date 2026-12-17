package cn.ruilin.village;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings({"UnstableApiUsage", "deprecation"})
public final class Villages extends JavaPlugin {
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
                                || sender.hasPermission("rosistructgpt.status")
                                || sender.hasPermission("ruilinvillages.status");
                    }

                    @Override
                    public void execute(CommandSourceStack source, String[] args) {
                        CommandSender sender = source.getSender();
                        if (!canUse(sender)) return;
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
