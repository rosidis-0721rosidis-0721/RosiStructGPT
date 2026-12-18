package cn.ruilin.village;

import org.bukkit.Location;
import org.bukkit.block.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.*;

import java.util.List;

final class ArenaGuard implements Listener {
    private final ChallengeService sites;

    ArenaGuard(ChallengeService sites) {
        this.sites = sites;
    }

    private boolean lock(Block b) {
        if (sites.empty()) return false;
        Encounter a = sites.at(b.getWorld(), b.getX(), b.getY(), b.getZ());
        return a != null && a.protect();
    }

    private boolean core(Location l) {
        if (l == null || l.getWorld() == null) return false;
        var a = sites.at(l);
        return a != null
                && a.protect()
                && a.sealed(new Encounter.Point(l.getBlockX(), l.getBlockY(), l.getBlockZ()));
    }

    private boolean core(Inventory inv) {
        if (sites.empty()) return false;
        if (inv instanceof DoubleChestInventory both)
            return core(both.getLeftSide()) || core(both.getRightSide());
        if (inv.getType() == InventoryType.PLAYER
                || inv.getType() == InventoryType.CRAFTING
                || inv.getType() == InventoryType.CREATIVE) return false;
        return core(inv.getLocation());
    }

    @EventHandler(ignoreCancelled = true)
    public void open(InventoryOpenEvent e) {
        if (core(e.getInventory())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("击败场地首领后才能开启核心箱。");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void move(InventoryMoveItemEvent e) {
        if (core(e.getSource()) || core(e.getDestination())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void click(InventoryClickEvent e) {
        if (core(e.getView().getTopInventory())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void drag(InventoryDragEvent e) {
        if (core(e.getView().getTopInventory())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void interact(PlayerInteractEvent e) {
        var b = e.getClickedBlock();
        if (b == null) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && sites.offer(e, b)) return;
        if (!lock(b)) return;
        var hand = e.getItem();
        String tool = hand == null ? "" : hand.getType().name();
        boolean altering =
                e.getAction() == Action.RIGHT_CLICK_BLOCK
                        && (tool.endsWith("_AXE")
                                || tool.endsWith("_HOE")
                                || tool.endsWith("_SHOVEL")
                                || tool.equals("BONE_MEAL")
                                || tool.equals("HONEYCOMB")
                                || tool.equals("SHEARS")
                                || tool.equals("BRUSH"));
        if (core(b.getLocation())
                || (altering && !(b.getState() instanceof Container))
                || e.getAction() == Action.PHYSICAL
                || b.getType() == org.bukkit.Material.TNT
                || b.getType().name().endsWith("_BED")
                || b.getType() == org.bukkit.Material.RESPAWN_ANCHOR) {
            e.setCancelled(true);
            if (core(b.getLocation()) && e.getHand() == EquipmentSlot.HAND)
                e.getPlayer().sendMessage("请先击败场地首领。");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void dig(BlockBreakEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void place(BlockPlaceEvent e) {
        if (lock(e.getBlockPlaced())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void multi(BlockMultiPlaceEvent e) {
        if (e.getReplacedBlockStates().stream().anyMatch(b -> lock(b.getBlock())))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void burn(BlockBurnEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void light(BlockIgniteEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void fade(BlockFadeEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void spread(BlockSpreadEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void flow(BlockFromToEvent e) {
        if (lock(e.getToBlock()) || lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void fill(PlayerBucketFillEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void pour(PlayerBucketEmptyEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void change(EntityChangeBlockEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void blast(EntityExplodeEvent e) {
        e.blockList().removeIf(this::lock);
    }

    @EventHandler(ignoreCancelled = true)
    public void blastBlock(BlockExplodeEvent e) {
        if (lock(e.getBlock())) e.setCancelled(true);
        else e.blockList().removeIf(this::lock);
    }

    @EventHandler(ignoreCancelled = true)
    public void extend(BlockPistonExtendEvent e) {
        if (piston(e, e.getBlocks())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void retract(BlockPistonRetractEvent e) {
        if (piston(e, e.getBlocks())) e.setCancelled(true);
    }

    private boolean piston(BlockPistonEvent e, List<Block> blocks) {
        var d = e.getDirection();
        if (lock(e.getBlock()) || lock(e.getBlock().getRelative(d))) return true;
        for (var b : blocks)
            if (lock(b) || lock(b.getRelative(d)) || lock(b.getRelative(d.getOppositeFace())))
                return true;
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void hanging(org.bukkit.event.hanging.HangingBreakEvent e) {
        var a = sites.at(e.getEntity().getLocation());
        if (a != null && a.protect()) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        if (e.getEntity() instanceof org.bukkit.entity.ArmorStand
                || e.getEntity() instanceof org.bukkit.entity.ItemFrame) {
            var a = sites.at(e.getEntity().getLocation());
            if (a != null && a.protect()) e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void armor(PlayerArmorStandManipulateEvent e) {
        var a = sites.at(e.getRightClicked().getLocation());
        if (a != null && a.protect()) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void harvest(PlayerHarvestBlockEvent e) {
        if (lock(e.getHarvestedBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void fertilize(BlockFertilizeEvent e) {
        if (lock(e.getBlock()) || e.getBlocks().stream().anyMatch(s -> lock(s.getBlock())))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void grow(StructureGrowEvent e) {
        if (e.getBlocks().stream().anyMatch(s -> lock(s.getBlock()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void portal(PortalCreateEvent e) {
        if (e.getBlocks().stream().anyMatch(s -> lock(s.getBlock()))) e.setCancelled(true);
    }
}
