package cn.ruilin.village;

import net.kyori.adventure.text.TextComponent;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;

import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Reconcile only the non-persistent, stationary actors of the encounter. */
final class ActorGuard {
    private static final String PREFIX = "rosistructgpt.actor.";
    private static final String BODY = "rosistructgpt.duel";
    private static final String BOX = "rosistructgpt.dialogue";

    static String token(UUID world, int x, int y, int z) {
        return PREFIX + world + "_" + x + "_" + y + "_" + z;
    }

    static String token(Location l) {
        return token(l.getWorld().getUID(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    // Pre-upgrade actors have no per-site token. For them require the entire old
    // signature AND the exact anchor. A different site token must never fall back to it.
    static boolean orphan(
            Encounter site,
            Set<String> tags,
            boolean tracked,
            double distanceSquared,
            boolean persistent,
            String type,
            String name,
            boolean frozen) {
        if (tracked || persistent || !(distanceSquared <= .01)) return false;
        boolean stamped = tags.stream().anyMatch(t -> t.startsWith(PREFIX));
        if (stamped && !tags.contains(PREFIX + site.key())) return false;
        if (type.equals("INTERACTION")) return tags.contains(BOX) && frozen;
        return tags.contains(BODY)
                && type.equals(site.cfg.appearance())
                && (stamped || (frozen && site.cfg.name().equals(name)));
    }

    // The caller runs on the loaded anchor region. No chunk requests and no tick scanner.
    static int sweep(Encounter site, Location anchor, Predicate<UUID> tracked) {
        if (!site.world.equals(anchor.getWorld().getUID())
                || !Bukkit.isOwnedByCurrentRegion(anchor)
                || !anchor.getWorld()
                        .isChunkLoaded(anchor.getBlockX() >> 4, anchor.getBlockZ() >> 4)) return 0;
        int removed = 0;
        for (Entity e : anchor.getWorld().getNearbyEntities(anchor, .40, .60, .40)) {
            if (!Bukkit.isOwnedByCurrentRegion(e) || !e.isValid() || e.isDead()) continue;
            Set<String> tags = e.getScoreboardTags();
            if (!tags.contains(BODY) && !tags.contains(BOX)) continue;
            boolean frozen;
            if (e instanceof Interaction box) {
                frozen = box.getInteractionWidth() == 1.55f && box.getInteractionHeight() == 2.2f;
            } else if (e instanceof LivingEntity body) {
                frozen =
                        !body.hasGravity()
                                && !body.isCollidable()
                                && body.isCustomNameVisible()
                                && ((body instanceof Mob mob && !mob.hasAI() && !mob.isAware())
                                        || (body instanceof Mannequin npc && npc.isImmovable()));
            } else continue;
            String name = e.customName() instanceof TextComponent t ? t.content() : "";
            if (orphan(
                    site,
                    tags,
                    tracked.test(e.getUniqueId()),
                    e.getLocation().distanceSquared(anchor),
                    e.isPersistent(),
                    e.getType().name(),
                    name,
                    frozen)) {
                // Never invoke the death/loot path when discarding a stale visual.
                e.remove();
                removed++;
            }
        }
        return removed;
    }

    private ActorGuard() {}
}
