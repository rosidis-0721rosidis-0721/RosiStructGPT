package cn.ruilin.village;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.function.BiPredicate;

/** Flat-floor combat motion. Never requests chunks or traverses an unsafe support. */
final class ActorMotion {
    private static final double SPEED = .22;
    private static final int STEPS = 6;

    static void stop(LivingEntity actor) {
        actor.setVelocity(new Vector());
        if (actor instanceof Mannequin m) m.setImmovable(true);
    }

    static boolean clear(double x, double z, double dx, double dz, double width,
                         double cx, double cz, double bound, BiPredicate<Integer, Integer> free) {
        if (!Double.isFinite(x + z + dx + dz + width + bound) || bound <= 0) return false;
        // Sweep expanded columns (conservative box enclosing the whole short step).
        double tx = x + dx * STEPS, tz = z + dz * STEPS;
        if (Math.max(Math.abs(x - cx), Math.abs(tx - cx)) + width > bound
                || Math.max(Math.abs(z - cz), Math.abs(tz - cz)) + width > bound) return false;
        for (int bx = Location.locToBlock(Math.min(x, tx) - width);
                bx <= Location.locToBlock(Math.max(x, tx) + width); bx++)
            for (int bz = Location.locToBlock(Math.min(z, tz) - width);
                    bz <= Location.locToBlock(Math.max(z, tz) + width); bz++)
                if (!free.test(bx, bz)) return false;
        return true;
    }

    private static boolean floor(World w, int y, int x, int z, int height) {
        if (!Bukkit.isOwnedByCurrentRegion(w, x >> 4, z >> 4)
                || !w.isChunkLoaded(x >> 4, z >> 4)
                || y <= w.getMinHeight() || y + height >= w.getMaxHeight()) return false;
        if (!w.getBlockAt(x, y - 1, z).getType().isSolid()) return false;
        for (int i = 0; i < height; i++)
            if (!w.getBlockAt(x, y + i, z).getType().isAir()) return false;
        return true;
    }

    static void step(Encounter a, LivingEntity actor, Player p) {
        Location here = actor.getLocation(), target = p.getLocation();
        double x = here.getX(), z = here.getZ();
        double dx = target.getX() - x, dz = target.getZ() - z;
        double d = Math.hypot(dx, dz);
        if (Math.abs(here.getY() - a.center.y()) > .15 || d <= 2.1
                || Math.abs(target.getY() - here.getY()) > 2) {
            stop(actor);
            return;
        }
        var v = new Vector(dx / d * SPEED, 0, dz / d * SPEED);
        var w = here.getWorld();
        int y = a.center.y(), height = Math.max(2, (int) Math.ceil(actor.getHeight()));
        double width = Math.max(.35, actor.getWidth() / 2 + .04);
        double bound = Math.min(16, a.radius - .5);
        for (double angle : new double[]{0, .9, -.9}) {
            var direction = v.clone().rotateAroundY(angle);
            if (!clear(x, z, direction.getX(), direction.getZ(), width,
                       a.center.x() + .5, a.center.z() + .5, bound,
                       (bx, bz) -> floor(w, y, bx, bz, height))) continue;
            if (actor instanceof Mannequin m) m.setImmovable(false);
            actor.setVelocity(direction);
            var face = here.clone().setDirection(new Vector(dx, 0, dz));
            actor.setRotation(face.getYaw(), 0);
            return;
        }
        stop(actor);
    }
}
