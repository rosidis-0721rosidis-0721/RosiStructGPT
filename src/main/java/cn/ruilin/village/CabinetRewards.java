package cn.ruilin.village;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.block.entity.SimpleStorageBlockEntityController;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Marker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only handles hidden markers placed at one cabinet in each generated house. */
final class CabinetRewards implements Listener {
    static final List<String> FOODS =
            List.of(
                    "farmersdelight:egg_sandwich",
                    "farmersdelight:chicken_sandwich",
                    "farmersdelight:hamburger",
                    "farmersdelight:cooked_rice",
                    "farmersdelight:dumplings");
    private static final long[] DELAYS = {1L, 5L, 20L, 60L};
    private final JavaPlugin plugin;
    private final AtomicBoolean warned = new AtomicBoolean();

    CabinetRewards(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onAdded(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Marker marker
                && marker.getScoreboardTags().contains(House.REWARD_MARKER)) {
            schedule(marker, 0);
        }
    }

    private void schedule(Marker marker, int attempt) {
        marker.getScheduler()
                .runDelayed(
                        plugin,
                        task -> {
                            try {
                                if (stock(marker)) return;
                                if (attempt + 1 < DELAYS.length) {
                                    schedule(marker, attempt + 1);
                                } else {
                                    warn("暂未写入橱柜奖励。下次加载该区块时重试。");
                                }
                            } catch (RuntimeException | LinkageError ex) {
                                warn("橱柜奖励写入异常 · " + ex);
                            }
                        },
                        null,
                        DELAYS[attempt]);
    }

    private void warn(String message) {
        if (warned.compareAndSet(false, true)) plugin.getLogger().warning(message);
    }

    private boolean stock(Marker marker) {
        if (!marker.isValid()) return true;
        var location = marker.getLocation();
        if (!Bukkit.isOwnedByCurrentRegion(location)) return false;
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        var stored = marker.getChunk().getPersistentDataContainer();
        var key =
                new NamespacedKey(
                        "ruilinvillages", "cabinet_" + (x & 15) + "_" + y + "_" + (z & 15));
        if (stored.has(key, PersistentDataType.BYTE)) {
            marker.remove();
            return true;
        }

        var state = CraftEngineBlocks.getCustomBlockState(location.getBlock());
        if (state == null) return false;
        if (!House.isCabinet(state.owner().value().id().toString())) {
            marker.remove();
            return true;
        }
        var ceWorld = BukkitAdaptor.adapt(marker.getWorld()).storageWorld();
        var pos = new BlockPos(x, y, z);
        var blockEntity = ceWorld.getBlockEntityAtIfLoaded(pos);
        if (blockEntity == null) return false;
        boolean[] stocked = {false};
        blockEntity.controller.let(
                SimpleStorageBlockEntityController.class,
                controller -> {
                    if (stocked[0]) return;
                    var inventory = controller.inventory();
                    if (inventory == null) return;
                    int slot = inventory.firstEmpty();
                    if (slot < 0) return;
                    int start = selection(marker.getUniqueId());
                    for (int offset = 0; offset < FOODS.size(); offset++) {
                        var definition =
                                CraftEngineItems.byId(FOODS.get((start + offset) % FOODS.size()));
                        if (definition == null) continue;
                        var food = definition.buildBukkitItem();
                        if (food == null || food.getType().isAir()) continue;
                        food.setAmount(1);
                        inventory.setItem(slot, food);
                        ceWorld.blockEntityChanged(pos);
                        stored.set(key, PersistentDataType.BYTE, (byte) 1);
                        stocked[0] = true;
                        return;
                    }
                });
        if (stocked[0]) marker.remove();
        return stocked[0];
    }

    static int selection(UUID uuid) {
        return Math.floorMod(uuid.hashCode(), FOODS.size());
    }
}
