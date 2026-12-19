package cn.ruilin.village;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.*;
import org.bukkit.entity.*;

import java.util.*;

/**
 * A single bounded cycle within the existing actor task. No block writes or additional entities.
 */
final class AbilityCycle {
    int stage, age, next, turn, resolve;
    Rules.Skill pending;

    void reset() {
        stage = age = turn = 0;
        next = 60;
        pending = null;
    }

    boolean tick(Encounter a, LivingEntity actor, List<Player> party) {
        var rule = a.cfg.rules();
        if (rule.skills().isEmpty() && rule.regen() == 0 && rule.changes().isEmpty()) return false;
        age += 5;
        int reached = Rules.stage(actor.getHealth(), a.health(false));
        if (reached > stage) {
            stage = reached;
            if (stage > 1) {
                var line = a.draw("phase" + stage, rule.changes());
                for (Player p : party)
                    if (!line.isEmpty())
                        p.sendMessage(
                                a.cfg.name()
                                        + " · "
                                        + line.replace("{phase}", String.valueOf(stage))
                                                .replace("{player}", p.getName()));
            }
        }
        if (stage < 4 && rule.regen() > 0 && age % 20 == 0 && !actor.isDead())
            actor.setHealth(
                    Math.min(
                            actor.getHealth() + rule.regen(),
                            actor.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH)
                                    .getValue()));
        if (rule.skills().isEmpty()) return false;
        if (age >= next && pending == null) {
            pending = rule.skills().get(turn++ % rule.skills().size());
            resolve = age + 40;
            String hint =
                    switch (pending) {
                        case RING -> "避开双环之间 / Stay out of the band between the rings";
                        case GATHER -> "进入白圈 / Enter the white circle";
                        case CROSS -> "避开十字 / Leave the cross";
                        case OUTER -> "退回内圈 / Return inside the ring";
                        case CENTER -> "离开中心 / Leave the center";
                    };
            for (var p : party) p.sendMessage(Component.text("2 s · " + hint, NamedTextColor.GOLD));
        }
        if (pending == null) return false;
        var c = a.center;
        double x = c.x() + .5, z = c.z() + .5, y = c.y() + .15, r = Math.min(16, a.radius);
        if (age == resolve - 40 || age == resolve - 15) {
            for (var p : party)
                for (int i = 0; i < 16; i++) {
                    if (pending == Rules.Skill.CROSS) {
                        double d = (i - 7.5) * r / 7.5;
                        dot(p, x + d, y, z);
                        dot(p, x, y, z + d);
                    } else {
                        double fraction = pending == Rules.Skill.OUTER ? .7 : pending == Rules.Skill.CENTER ? .6 : .4;
                        double dx = Math.cos(i * Math.PI / 8) * r * fraction,
                                dz = Math.sin(i * Math.PI / 8) * r * fraction;
                        dot(p, x + dx, y, z + dz);
                        if (pending == Rules.Skill.RING) dot(p, x + 2 * dx, y, z + 2 * dz);
                    }
                }
        }
        if (age >= resolve) {
            Rules.Skill skill = pending;
            pending = null;
            next = age + Math.max(50, 120 - stage * 10 - (int) Math.min(6, a.used()) * 5);
            for (var p : party) {
                if (!p.isValid() || p.isDead() || !Bukkit.isOwnedByCurrentRegion(p)) continue;
                var l = p.getLocation();
                if (Rules.hits(skill, l.getX() - x, l.getZ() - z, r)) p.damage(a.damage(), actor);
            }
        }
        return true;
    }

    private static void dot(Player p, double x, double y, double z) {
        p.spawnParticle(Particle.END_ROD, x, y, z, 1, 0, 0, 0, 0);
    }
}
