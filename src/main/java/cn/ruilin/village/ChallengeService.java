package cn.ruilin.village;

import static cn.ruilin.village.Encounter.*;
import static cn.ruilin.village.Encounter.Phase.*;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;

import io.papermc.paper.command.brigadier.*;
import io.papermc.paper.datacomponent.item.ResolvableProfile;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;

/** New encounters are opt-in. All live entity work is dispatched on the owner's scheduler. */
@SuppressWarnings({"UnstableApiUsage", "deprecation"})
final class ChallengeService implements Listener {
    private static final String MARK = "rosistructgpt.arena.", TAG = "rosistructgpt.duel";
    private final JavaPlugin plugin;
    private final Path home, dir;
    private final Map<String, ResolvableProfile> skins = new HashMap<>();
    private final Map<String, ItemStack> wings = new HashMap<>();
    private final Map<String, Profile> profiles = new LinkedHashMap<>();
    private final Map<String, Encounter> sites = new ConcurrentHashMap<>();
    private final Map<UUID, Encounter> assigned = new ConcurrentHashMap<>();
    private final Map<Encounter, LivingEntity> actors = new ConcurrentHashMap<>();
    private final Set<Encounter> starting = ConcurrentHashMap.newKeySet();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> clicks = new ConcurrentHashMap<>();

    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();
    private final Map<Encounter, Long> lastGreeting = new ConcurrentHashMap<>();

    private record Cell(UUID world, int x, int z) {}

    private final Map<Cell, Set<Encounter>> index = new ConcurrentHashMap<>();

    ChallengeService(JavaPlugin plugin, Path home) {
        this.plugin = plugin;
        this.home = home;
        dir = home.resolve("encounters/sites");
    }

    @SuppressWarnings("unchecked")
    String start() throws Exception {
        Files.createDirectories(dir);
        Path config = home.resolve("encounters.yml");
        if (Files.notExists(config))
            try (var in = plugin.getResource("initial/encounters.yml")) {
                Files.copy(Objects.requireNonNull(in), config);
            }
        Map<String, Object> root = VillageBootstrap.parse(Files.readString(config));
        var rows =
                new LinkedHashMap<>(
                        (Map<String, Object>)
                                Objects.requireNonNull(root.get("profiles"), "profiles"));
        for (String key : rows.keySet())
            Nbt.require(!key.contains(":"), "Namespaced IDs are reserved for content packs");
        if (VillageBootstrap.output != null)
            rows.putAll(VillageBootstrap.output.content().profiles);
        for (var row : rows.entrySet()) {
            Profile cfg = Profile.read(row.getKey(), (Map<String, Object>) row.getValue());
            checkItem(cfg.cost(), cfg.amount());
            checkItem(cfg.reward(), cfg.quantity());
            for (String type : cfg.rules().costs().keySet()) checkItem(type, 1);
            for (var drop : cfg.rules().prizes()) checkItem(drop.type(), drop.max());
            if (!cfg.rules().skinFile().isEmpty())
                try {
                    skins.put(cfg.id(), SignedSkin.read(home, cfg.rules().skinFile()).profile());
                } catch (Exception | LinkageError e) {
                    plugin.getLogger()
                            .warning(
                                    "Skin unavailable / 皮肤不可用 " + cfg.id() + ": " + e.getMessage());
                }
            if (!cfg.rules().wings().isEmpty()) {
                var visual = new ItemStack(Material.ELYTRA);
                var meta = visual.getItemMeta();
                var component = meta.getEquippable();
                component.setSlot(EquipmentSlot.CHEST);
                component.setModel(
                        Objects.requireNonNull(NamespacedKey.fromString(cfg.rules().wings())));
                meta.setEquippable(component);
                visual.setItemMeta(meta);
                wings.put(cfg.id(), visual);
            }
            profiles.put(row.getKey(), cfg);
        }
        try (var files = Files.list(dir)) {
            for (Path p : files.filter(x -> x.toString().endsWith(".properties")).toList()) {
                Encounter a = Encounter.load(p, profiles);
                if (!put(a, false)) throw new IOException("场地重叠 " + p);
            }
        }
        if (profiles.isEmpty()) return "未配置交互首领 / No encounter profiles configured.";
        var manager = plugin.getServer().getPluginManager();
        manager.registerEvents(this, plugin);
        manager.registerEvents(new ArenaGuard(this), plugin);
        plugin.registerCommand(
                "rschallenge",
                new BasicCommand() {
                    @Override
                    public boolean canUse(org.bukkit.command.CommandSender sender) {
                        return sender instanceof Player;
                    }

                    @Override
                    public void execute(CommandSourceStack source, String[] args) {
                        if (source.getSender() instanceof Player p)
                            p.getScheduler()
                                    .run(
                                            plugin,
                                            t -> {
                                                Encounter a = at(p.getLocation());
                                                if (a == null) {
                                                    p.sendMessage("请先进入挑战场地。");
                                                    return;
                                                }
                                                if (args.length > 0) {
                                                    if (args.length == 1
                                                            && args[0].equalsIgnoreCase("recall"))
                                                        recall(p, a);
                                                    else if (args.length == 2
                                                            && (args[0].equalsIgnoreCase("accept")
                                                                    || args[0].equalsIgnoreCase(
                                                                            "decline")))
                                                        answer(
                                                                p,
                                                                a,
                                                                args[1],
                                                                args[0].equalsIgnoreCase("accept"));
                                                    else p.sendMessage("请右键首领，再点击聊天栏中的选项。");
                                                    return;
                                                }
                                                if (!a.locked()) {
                                                    p.sendMessage("已通关。" + recallHint(a));
                                                    return;
                                                }
                                                talk(p, a);
                                            },
                                            null);
                    }
                });
        for (Encounter a : sites.values()) {
            World w = Bukkit.getWorld(a.world);
            if (w != null) queue(a, w);
        }
        return "交互首领 / Encounter profiles " + profiles.size() + " · 场地 / Sites " + sites.size();
    }

    private static void checkItem(String id, int n) {
        Material m = Material.valueOf(id);
        if (!m.isItem()
                || m.isAir()
                || m.name().endsWith("BANNER_PATTERN")
                || n > m.getMaxStackSize()) throw new IllegalArgumentException("物品或数量无效 " + id);
    }

    private static Location loc(Encounter a, World w) {
        return new Location(w, a.center.x() + .5, a.center.y(), a.center.z() + .5);
    }

    private static Point point(Location l) {
        return new Point(l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    private static boolean owner(Encounter a, World w) {
        return w.getUID().equals(a.world)
                && Bukkit.isOwnedByCurrentRegion(w, a.center.x() >> 4, a.center.z() >> 4)
                && w.isChunkLoaded(a.center.x() >> 4, a.center.z() >> 4);
    }

    private static boolean validPlayer(Player p) {
        return Bukkit.isOwnedByCurrentRegion(p)
                && p.isOnline()
                && !p.isDead()
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
    }

    private static boolean inside(Encounter a, Location l) {
        return l.getWorld().getUID().equals(a.world)
                && a.contains(l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    private static boolean eligible(Encounter a, Player p) {
        return validPlayer(p) && a.round.eligible(p.getUniqueId()) && inside(a, p.getLocation());
    }

    private void warn(Encounter a, String msg, Throwable ex) {
        if (warned.add(a.key() + msg))
            plugin.getLogger().log(Level.WARNING, "交互首领 " + a.key() + " " + msg, ex);
    }

    private void cells(Encounter a, boolean add) {
        for (int x = (a.center.x() - a.radius) >> 4; x <= (a.center.x() + a.radius) >> 4; x++)
            for (int z = (a.center.z() - a.radius) >> 4; z <= (a.center.z() + a.radius) >> 4; z++) {
                var key = new Cell(a.world, x, z);
                if (add) index.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(a);
                else
                    index.computeIfPresent(
                            key,
                            (k, set) -> {
                                set.remove(a);
                                return set.isEmpty() ? null : set;
                            });
            }
    }

    private synchronized boolean put(Encounter a, boolean save) throws IOException {
        for (int x = (a.center.x() - a.radius) >> 4; x <= (a.center.x() + a.radius) >> 4; x++)
            for (int z = (a.center.z() - a.radius) >> 4; z <= (a.center.z() + a.radius) >> 4; z++) {
                var candidates = index.get(new Cell(a.world, x, z));
                if (candidates != null && candidates.stream().anyMatch(a::overlaps)) return false;
            }
        if (save) a.save(dir, false);
        sites.put(a.key(), a);
        cells(a, true);
        return true;
    }

    boolean empty() {
        return index.isEmpty();
    }

    Encounter at(Location l) {
        return at(l.getWorld(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    Encounter at(World w, int x, int y, int z) {
        if (index.isEmpty()) return null;
        var candidates = index.get(new Cell(w.getUID(), x >> 4, z >> 4));
        if (candidates != null) for (Encounter a : candidates) if (a.contains(x, y, z)) return a;
        return null;
    }

    private boolean current(Encounter a) {
        return sites.get(a.key()) == a;
    }

    @EventHandler
    public void chunk(ChunkLoadEvent e) {
        if (index.isEmpty()) return;
        var c = e.getChunk();
        var found = index.get(new Cell(e.getWorld().getUID(), c.getX(), c.getZ()));
        if (found != null)
            for (Encounter a : found)
                if ((a.center.x() >> 4) == c.getX() && (a.center.z() >> 4) == c.getZ())
                    queue(a, e.getWorld());
    }

    @EventHandler
    public void marker(EntityAddToWorldEvent e) {
        if (!(e.getEntity() instanceof Marker m)) return;
        for (String tag : m.getScoreboardTags())
            if (tag.startsWith(MARK)) {
                Profile cfg = profiles.get(tag.substring(MARK.length()));
                if (cfg == null) return;
                var location = m.getLocation();
                Bukkit.getRegionScheduler()
                        .runDelayed(
                                plugin,
                                location,
                                t -> {
                                    if (!Bukkit.isOwnedByCurrentRegion(m) || !m.isValid()) return;
                                    Encounter a =
                                            new Encounter(
                                                    location.getWorld().getUID(),
                                                    point(location),
                                                    cfg);
                                    try {
                                        if (put(a, true)) {
                                            m.remove();
                                            queue(a, location.getWorld());
                                        } else if (sites.containsKey(a.key())) m.remove();
                                        else warn(a, "与现有场地重叠，保留标记", null);
                                    } catch (IOException ex) {
                                        warn(a, "保存标记失败", ex);
                                    }
                                },
                                1);
                return;
            }
    }

    private void queue(Encounter a, World w) {
        if (!a.locked() || !current(a) || actors.containsKey(a) || !starting.add(a)) return;
        Bukkit.getRegionScheduler()
                .runDelayed(
                        plugin,
                        loc(a, w),
                        t -> {
                            starting.remove(a);
                            if (!current(a) || !a.locked() || actors.containsKey(a) || !owner(a, w))
                                return;
                            try {
                                if (!spawn(a, w))
                                    warn(a, "未能生成，请检查中心空气格、难度和生物生成限制，再执行 arena reset", null);
                            } catch (RuntimeException | LinkageError e) {
                                warn(a, "生成异常", e);
                            }
                        },
                        4);
    }

    private static boolean room(Location l) {
        for (int i = 0; i < 3; i++)
            if (!l.clone().add(0, i, 0).getBlock().isPassable()) return false;
        return true;
    }

    private boolean spawn(Encounter a, World w) {
        if (!owner(a, w) || !current(a) || actors.containsKey(a)) return false;
        Profile p = a.cfg;
        Location l = loc(a, w);
        if (!room(l)
                || (w.getDifficulty() == Difficulty.PEACEFUL
                        && !p.appearance().equals("MANNEQUIN"))) return false;
        ActorGuard.sweep(a, l, assigned::containsKey);
        var type =
                Objects.requireNonNull(EntityType.valueOf(p.appearance()).getEntityClass())
                        .asSubclass(LivingEntity.class);
        LivingEntity actor =
                w.spawn(
                        l,
                        type,
                        CreatureSpawnEvent.SpawnReason.CUSTOM,
                        false,
                        m -> {
                            m.addScoreboardTag(TAG);
                            m.addScoreboardTag(ActorGuard.token(l));
                            m.setPersistent(false);
                            m.setInvulnerable(true);
                            m.customName(Component.text(p.name(), NamedTextColor.GOLD));
                            m.setCustomNameVisible(true);
                            m.setGravity(false);
                            m.setCollidable(false);
                            m.setSilent(true);
                            if (m instanceof Mob mob) {
                                mob.setAI(false);
                                mob.setAware(false);
                                mob.setCanPickupItems(false);
                                mob.setRemoveWhenFarAway(false);
                                if (mob instanceof Zombie z) z.setAdult();
                            }
                            if (m instanceof Mannequin npc) {
                                npc.setImmovable(true);
                                npc.setDescription(Component.text("右键交谈"));
                                if (skins.containsKey(p.id())) {
                                    npc.setProfile(skins.get(p.id()));
                                    SignedSkin.layers(npc);
                                } else if (!p.skin().isBlank())
                                    npc.setProfile(
                                            ResolvableProfile.resolvableProfile()
                                                    .name(p.skin())
                                                    .build());
                            }
                            Objects.requireNonNull(m.getAttribute(Attribute.MAX_HEALTH))
                                    .setBaseValue(a.health(a.canRecall()));
                            m.setHealth(a.health(a.canRecall()));
                            var kb = m.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                            if (kb != null) kb.setBaseValue(1);
                        });
        if (!actor.isValid()) return false;
        if (actors.putIfAbsent(a, actor) != null) {
            actor.remove();
            return false;
        }
        assigned.put(actor.getUniqueId(), a);
        if (wings.containsKey(p.id())) displayLater(actor, a, null);
        actor.getScheduler()
                .runAtFixedRate(
                        plugin,
                        new java.util.function.Consumer<
                                io.papermc.paper.threadedregions.scheduler.ScheduledTask>() {
                            final AbilityCycle cycle = new AbilityCycle();
                            int attack, previous = -1;

                            public void accept(
                                    io.papermc.paper.threadedregions.scheduler.ScheduledTask task) {
                                if (!current(a)
                                        || actors.get(a) != actor
                                        || !actor.isValid()
                                        || !a.locked()) {
                                    task.cancel();
                                    return;
                                }
                                try {
                                    if (a.round.phase == WAITING) return;
                                    List<Player> players = new ArrayList<>();
                                    for (Player target : Bukkit.getOnlinePlayers())
                                        if (eligible(a, target)) players.add(target);
                                    var before = a.round.phase;
                                    a.round.tick(
                                            5,
                                            !players.isEmpty(),
                                            System.currentTimeMillis(),
                                            p.reset());
                                    if (a.round.phase == WAITING) {
                                        restore(a, actor);
                                        attack = 0;
                                        previous = -1;
                                        return;
                                    }
                                    if (a.round.phase == COUNTDOWN) {
                                        int remain = (a.round.remaining + 19) / 20;
                                        if (previous != remain)
                                            for (Player player : players)
                                                player.sendActionBar(
                                                        Component.text(
                                                                p.name() + " · " + remain + " 秒后开战",
                                                                NamedTextColor.GOLD));
                                        previous = remain;
                                        return;
                                    }
                                    if (before == COUNTDOWN) {
                                        ActorGuard.sweep(a, loc(a, w), assigned::containsKey);
                                        cycle.reset();
                                        actor.setInvulnerable(false);
                                        actor.setSilent(false);
                                        if (actor instanceof Mannequin npc)
                                            npc.setDescription(Component.text("战斗中"));
                                        String opening = a.chooseLine(false);
                                        for (Player player : players) {
                                            player.sendMessage("挑战开始 · " + p.name());
                                            if (!opening.isEmpty())
                                                player.sendMessage(
                                                        voice(p, player.getName(), opening));
                                        }
                                        attack = 0;
                                    }
                                    if (players.isEmpty()) {
                                        if (p.rules().pursuit()) ActorMotion.stop(actor);
                                        cycle.pending = null;
                                        return;
                                    }
                                    if (p.rules().pursuit()) {
                                        Player closest = players.stream()
                                                .min(Comparator.comparingDouble(v -> v.getLocation().distanceSquared(actor.getLocation())))
                                                .orElseThrow();
                                        ActorMotion.step(a, actor, closest);
                                    }
                                    boolean casting = cycle.tick(a, actor, players);
                                    if (casting && !p.rules().pursuit()) {
                                        attack = 0;
                                        return;
                                    }
                                    if ((attack += 5) < p.interval()) return;
                                    attack = 0;
                                    Player victim =
                                            players.stream()
                                                    .filter(actor::hasLineOfSight)
                                                    .min(
                                                            Comparator.comparingDouble(
                                                                    v ->
                                                                            v.getLocation()
                                                                                    .distanceSquared(
                                                                                            actor
                                                                                                    .getLocation())))
                                                    .orElse(null);
                                    if (victim == null) return;
                                    if (p.rules().pursuit() && victim.getLocation().distanceSquared(actor.getLocation()) > 9) return;
                                    var from = actor.getEyeLocation();
                                    var delta =
                                            victim.getEyeLocation()
                                                    .toVector()
                                                    .subtract(from.toVector());
                                    if (delta.lengthSquared() > .01) {
                                        var facing = from.clone().setDirection(delta);
                                        actor.setRotation(facing.getYaw(), facing.getPitch());
                                        int n =
                                                Math.min(
                                                        36,
                                                        Math.max(2, (int) (delta.length() * 2)));
                                        delta.multiply(1.0 / n);
                                        for (int i = 1; i < n; i++)
                                            w.spawnParticle(
                                                    Particle.END_ROD,
                                                    from.add(delta),
                                                    1,
                                                    0,
                                                    0,
                                                    0,
                                                    0);
                                    }
                                    actor.swingMainHand();
                                    var source =
                                            org.bukkit.damage.DamageSource.builder(
                                                            org.bukkit.damage.DamageType.MOB_ATTACK)
                                                    .withDirectEntity(actor)
                                                    .withCausingEntity(actor)
                                                    .build();
                                    victim.damage(a.damage(), source);
                                } catch (RuntimeException | LinkageError ex) {
                                    warn(a, "战斗异常，重置为等待状态", ex);
                                    a.round.reset(false);
                                    restore(a, actor);
                                }
                            }
                        },
                        null,
                        5,
                        5);
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void track(io.papermc.paper.event.player.PlayerTrackEntityEvent e) {
        if (wings.isEmpty() || !(e.getEntity() instanceof Mannequin m)) return;
        var a = assigned.get(m.getUniqueId());
        if (a != null && wings.containsKey(a.cfg.id())) displayLater(m, a, e.getPlayer());
    }

    private void displayLater(LivingEntity m, Encounter a, Player single) {
        m.getScheduler()
                .runDelayed(
                        plugin,
                        t -> {
                            if (actors.get(a) != m || !m.isValid() || !a.locked()) return;
                            for (Player viewer :
                                    (single == null ? m.getTrackedBy() : Set.of(single)))
                                if (Bukkit.isOwnedByCurrentRegion(viewer)
                                        && viewer.isOnline()
                                        && m.isTrackedBy(viewer))
                                    viewer.sendEquipmentChange(
                                            m, EquipmentSlot.CHEST, wings.get(a.cfg.id()));
                        },
                        null,
                        2);
    }

    private void restore(Encounter a, LivingEntity actor) {
        actor.setInvulnerable(true);
        if (a.cfg.rules().pursuit()) {
            ActorMotion.stop(actor);
            if (actor.getLocation().distanceSquared(loc(a, actor.getWorld())) > .04) {
                // Removal handler returns the encounter to its loaded anchor.
                actor.remove();
                return;
            }
        }
        actor.setSilent(true);
        actor.setFireTicks(0);
        for (var effect : actor.getActivePotionEffects())
            actor.removePotionEffect(effect.getType());
        actor.setHealth(a.health(false));
        if (actor instanceof Mannequin npc) npc.setDescription(Component.text("右键交谈"));
    }

    @EventHandler
    public void removed(EntityRemoveFromWorldEvent e) {
        Entity entity = e.getEntity();
        if (!(entity instanceof LivingEntity)) return;
        Encounter a = assigned.remove(entity.getUniqueId());
        if (a == null) return;
        if (actors.remove(a, entity) && current(a) && a.locked()) {
            a.round.reset(false);
            queue(a, entity.getWorld());
        }
    }

    private void talk(Player p, Encounter a) {
        if (!validPlayer(p)) {
            p.sendMessage("请使用生存或冒险模式参与挑战。");
            return;
        }
        LivingEntity npc = actors.get(a);
        if (npc == null
                || !Bukkit.isOwnedByCurrentRegion(npc)
                || !npc.isValid()
                || !inside(a, p.getLocation())
                || p.getLocation().distanceSquared(npc.getLocation()) > 36) {
            p.sendMessage("请靠近首领后再交谈。");
            return;
        }
        if (a.round.phase != WAITING
                && (a.cfg.mode() != Mode.JOIN || a.round.party.contains(p.getUniqueId()))) {
            p.sendMessage(a.round.eligible(p.getUniqueId()) ? "本轮挑战已开启。" : "当前是其他玩家的单人挑战。");
            return;
        }
        UUID who = p.getUniqueId();
        long now = System.currentTimeMillis();
        Long old = clicks.put(who, now);
        if (old != null && now - old < 650) return;
        Profile cfg = a.cfg;
        Prompt prompt = Prompt.issue(who, a, npc.getUniqueId(), now);
        prompts.put(who, prompt);
        // A second player opening the prompt in a group can read it privately without repeating
        // every line to everyone. Only the initiator gets the usable choices.
        boolean shared = false;
        if (cfg.mode() != Mode.SOLO && a.round.phase == WAITING) {
            Long last = lastGreeting.get(a);
            if (last == null || now - last >= 6000) {
                lastGreeting.put(a, now);
                shared = true;
            }
        }
        for (String line : cfg.dialogue()) {
            Component text = voice(cfg, p.getName(), line);
            if (shared) scene(a, who, text);
            else p.sendMessage(text);
        }
        String mode =
                switch (cfg.mode()) {
                    case PUBLIC -> "公开挑战 · 确认后场内生存及冒险玩家均参战";
                    case SOLO -> "单人挑战 · 仅你参战";
                    case JOIN -> "自愿参战 · 每位玩家须自行确认";
                };
        p.sendMessage(Component.text(mode, NamedTextColor.AQUA));
        p.sendMessage(
                choice(cfg.yes(), "accept", prompt, NamedTextColor.GREEN)
                        .append(Component.text("   "))
                        .append(choice(cfg.no(), "decline", prompt, NamedTextColor.GRAY))
                        .append(Component.text("  30 秒内有效", NamedTextColor.DARK_GRAY)));
    }

    static Component voice(Profile cfg, String name, String line) {
        String words = line.replace("{player}", name).replace("{boss}", cfg.name());
        return Component.text("「" + cfg.name() + "」 ", NamedTextColor.GOLD)
                .append(Component.text(words, NamedTextColor.WHITE));
    }

    static Component choice(String label, String action, Prompt prompt, NamedTextColor color) {
        return Component.text("【" + label + "】", color)
                .clickEvent(ClickEvent.runCommand("/rschallenge " + action + " " + prompt.code()));
    }

    private void scene(Encounter a, UUID speaker, Component text) {
        if (a.cfg.mode() == Mode.SOLO) {
            Player recipient = Bukkit.getPlayer(speaker);
            if (recipient != null) deliver(a, speaker, recipient, text);
            return;
        }
        for (Player recipient : Bukkit.getOnlinePlayers()) deliver(a, speaker, recipient, text);
    }

    private void deliver(Encounter a, UUID who, Player viewer, Component text) {
        if (!Bukkit.isOwnedByCurrentRegion(viewer) || !viewer.isOnline()) return;
        Location l = viewer.getLocation();
        if (a.hears(who, viewer.getUniqueId(), l.getWorld().getUID(), point(l)))
            viewer.sendMessage(text);
    }

    private void answer(Player p, Encounter a, String code, boolean yes) {
        UUID who = p.getUniqueId();
        Prompt pending = prompts.get(who);
        LivingEntity npc = actors.get(a);
        if (pending == null
                || npc == null
                || !current(a)
                || !validPlayer(p)
                || !Bukkit.isOwnedByCurrentRegion(npc)
                || !npc.isValid()
                || !pending.valid(code, who, a, npc.getUniqueId(), System.currentTimeMillis())
                || !inside(a, p.getLocation())
                || p.getLocation().distanceSquared(npc.getLocation()) > 36
                || !prompts.remove(who, pending)) {
            p.sendMessage("选项已失效或距离过远，请靠近首领重新交谈。");
            return;
        }
        if (!yes) {
            p.sendMessage("你暂时谢绝了挑战。");
            return;
        }
        boolean first = a.round.phase == WAITING;
        if (!a.round.confirm(who, pending.epoch(), a.cfg.countdown())) {
            p.sendMessage("这次邀请已失效，请重新交谈。");
            return;
        }
        scene(
                a,
                who,
                Component.text("「" + p.getName() + "」 ", NamedTextColor.AQUA)
                        .append(Component.text(a.cfg.yes(), NamedTextColor.WHITE)));
        if (first) {
            scene(a, who, voice(a.cfg, p.getName(), a.cfg.reply()));
            scene(a, who, Component.text(a.cfg.countdown() + " 秒后开战。", NamedTextColor.GOLD));
        } else p.sendMessage("已加入挑战 · " + a.cfg.name());
    }

    static String recallHint(Encounter a) {
        if (a.remaining() == 0) return a.quota() + "。本场地无法继续复召。";
        if (!a.cfg.rules().costs().isEmpty())
            return a.quota() + " · " + a.progress() + " · /rschallenge recall";
        return a.quota()
                + "。主手持 "
                + a.cfg.amount()
                + " × "
                + a.cfg.cost()
                + "，在中心 5 格内输入 /rschallenge recall。";
    }

    private void interact(PlayerInteractEntityEvent e) {
        Encounter a = assigned.get(e.getRightClicked().getUniqueId());
        if (a == null) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) talk(e.getPlayer(), a);
    }

    @EventHandler(ignoreCancelled = true)
    public void right(PlayerInteractEntityEvent e) {
        interact(e);
    }

    @EventHandler(ignoreCancelled = true)
    public void rightAt(PlayerInteractAtEntityEvent e) {
        interact(e);
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        clicks.remove(e.getPlayer().getUniqueId());
        prompts.remove(e.getPlayer().getUniqueId());
    }

    boolean offer(PlayerInteractEvent e, Block b) {
        if (empty()) return false;
        var a = at(b.getLocation());
        if (a == null
                || !a.canRecall()
                || a.cfg.rules().costs().isEmpty()
                || !a.center.equals(new Point(b.getX(), b.getY() + 1, b.getZ()))) return false;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) recall(e.getPlayer(), a);
        return true;
    }

    private void recall(Player p, Encounter a) {
        if (!validPlayer(p)
                || !current(a)
                || a.locked()
                || !owner(a, p.getWorld())
                || p.getLocation().distanceSquared(loc(a, p.getWorld())) > 25) {
            p.sendMessage("首通后请在场地中心 5 格内使用。");
            return;
        }
        synchronized (a) {
            if (!current(a) || !a.canRecall()) {
                p.sendMessage(a.quota() + "。此时无法复召。");
                return;
            }
            if (actors.containsKey(a)) {
                p.sendMessage("请等待上一个首领消失，再召唤。");
                return;
            }
            ItemStack item = p.getInventory().getItemInMainHand().clone();
            if (!a.cfg.rules().costs().isEmpty()) {
                String material = item.getType().name();
                int n = a.take(material, item.getAmount());
                if (n <= 0 || !item.isSimilar(new ItemStack(item.getType()))) {
                    p.sendMessage(recallHint(a));
                    return;
                }
                boolean full = a.completes(material, n), paid = false;
                try {
                    if (full && !spawn(a, p.getWorld())) {
                        p.sendMessage("Not enough room / 中心空间不足");
                        return;
                    }
                    if (!item.equals(p.getInventory().getItemInMainHand()))
                        throw new IllegalStateException("Hand changed");
                    var rest = item.clone();
                    rest.setAmount(item.getAmount() - n);
                    p.getInventory().setItemInMainHand(rest.getAmount() == 0 ? null : rest);
                    paid = true;
                    a.deposit(dir, material, n);
                } catch (IOException | RuntimeException | LinkageError ex) {
                    if (paid) p.getInventory().setItemInMainHand(item);
                    var actor = actors.get(a);
                    if (full && actor != null && Bukkit.isOwnedByCurrentRegion(actor))
                        actor.remove();
                    warn(a, "Contribution failed / 复召失败", ex);
                    p.sendMessage("Payment cancelled / 本次投入已取消");
                    return;
                }
                if (full) recalled(p, a);
                else p.sendMessage(a.progress());
                return;
            }
            if (!item.isSimilar(new ItemStack(Material.valueOf(a.cfg.cost())))
                    || item.getAmount() < a.cfg.amount()) {
                p.sendMessage("主手需要未改名的原版 " + a.cfg.cost() + " × " + a.cfg.amount());
                return;
            }
            boolean deducted = false;
            try {
                if (!spawn(a, p.getWorld())) {
                    p.sendMessage("召唤失败，请检查中心空间及难度。未扣材料和次数。");
                    return;
                }
                if (!p.getInventory().getItemInMainHand().equals(item))
                    throw new IllegalStateException("召唤时主手物品已变化");
                ItemStack paid = item.clone();
                paid.setAmount(item.getAmount() - a.cfg.amount());
                p.getInventory().setItemInMainHand(paid.getAmount() == 0 ? null : paid);
                deducted = true;
                if (!a.recordRecall(dir)) throw new IllegalStateException("场地状态已变化");
            } catch (IOException | RuntimeException | LinkageError ex) {
                if (deducted) p.getInventory().setItemInMainHand(item);
                var actor = actors.get(a);
                if (actor != null && Bukkit.isOwnedByCurrentRegion(actor)) actor.remove();
                warn(a, "重新召唤失败", ex);
                p.sendMessage("复召失败，请联系管理员。");
                return;
            }
            recalled(p, a);
        }
    }

    private void recalled(Player p, Encounter a) {
        var line = a.draw("recall", a.cfg.rules().recalls());
        if (!line.isEmpty()) scene(a, p.getUniqueId(), voice(a.cfg, p.getName(), line));
        p.sendMessage("已复召，请右键首领交谈。核心箱不会补货。" + a.quota());
    }

    static Component defeatMessage(String player, String boss) {
        return Component.text(player)
                .append(Component.text(" 被 "))
                .append(Component.text(boss, NamedTextColor.LIGHT_PURPLE))
                .append(Component.text(" 击杀了"));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void playerDeath(PlayerDeathEvent event) {
        if (event.deathMessage() == null || !event.getShowDeathMessages()) return;
        var source = event.getDamageSource();
        var cause = source.getCausingEntity();
        var direct = source.getDirectEntity();
        Encounter owner = cause == null ? null : assigned.get(cause.getUniqueId());
        if (owner == null && direct != null) owner = assigned.get(direct.getUniqueId());
        if (owner == null
                && direct instanceof Projectile shot
                && Bukkit.isOwnedByCurrentRegion(shot)
                && shot.getShooter() instanceof Entity shooter)
            owner = assigned.get(shooter.getUniqueId());
        if (owner != null)
            event.deathMessage(defeatMessage(event.getEntity().getName(), owner.cfg.name()));
    }

    private boolean managed(Entity e) {
        return assigned.containsKey(e.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        Encounter a = assigned.get(e.getEntity().getUniqueId());
        if (a != null) {
            if (a.round.phase != ACTIVE || !(e instanceof EntityDamageByEntityEvent hit)) {
                e.setCancelled(true);
                return;
            }
            Entity direct = hit.getDamager();
            if (!Bukkit.isOwnedByCurrentRegion(direct)) {
                e.setCancelled(true);
                return;
            }
            Object source = direct instanceof Projectile shot ? shot.getShooter() : direct;
            if (!(source instanceof Player p)
                    || !eligible(a, p)
                    || (direct == p
                            && hit.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                            && hit.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK))
                e.setCancelled(true);
        } else if (e instanceof EntityDamageByEntityEvent hit) {
            Encounter src = assigned.get(hit.getDamager().getUniqueId());
            if (src != null
                    && (src.round.phase != ACTIVE
                            || !(e.getEntity() instanceof Player p)
                            || !eligible(src, p))) e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void target(EntityTargetLivingEntityEvent e) {
        if (managed(e.getEntity()) || (e.getTarget() != null && managed(e.getTarget())))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void knock(EntityKnockbackEvent e) {
        if (managed(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void fire(EntityCombustEvent e) {
        if (managed(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void portal(EntityTeleportEvent e) {
        if (managed(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void mount(EntityMountEvent e) {
        if (managed(e.getEntity()) || managed(e.getMount())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void potion(EntityPotionEffectEvent e) {
        if (managed(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void transform(EntityTransformEvent e) {
        if (managed(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void leash(PlayerLeashEntityEvent e) {
        if (managed(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void death(EntityDeathEvent e) {
        Encounter a = assigned.get(e.getEntity().getUniqueId());
        if (a == null) return;
        if (a.round.phase != ACTIVE) {
            e.setCancelled(true);
            e.setReviveHealth(a.health(false));
            return;
        }
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.getDrops().add(new ItemStack(Material.valueOf(a.cfg.reward()), a.cfg.quantity()));
        long round = a.used() + 1;
        var rng = ThreadLocalRandom.current();
        for (var x : a.cfg.rules().prizes())
            if (round >= x.from() && round <= x.until() && rng.nextDouble() < x.chance())
                e.getDrops()
                        .add(
                                new ItemStack(
                                        Material.valueOf(x.type()),
                                        rng.nextInt(x.min(), x.max() + 1)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void finish(EntityDeathEvent e) {
        Encounter a = assigned.get(e.getEntity().getUniqueId());
        if (a == null || !current(a) || a.round.phase != ACTIVE) return;
        UUID speaker = a.round.party.stream().findFirst().orElse(null);
        synchronized (a) {
            try {
                a.save(dir, true);
                a.round.reset(true);
            } catch (IOException ex) {
                warn(a, "无法保存胜利，场地保持保护", ex);
                return;
            }
        }
        if (speaker != null) {
            String farewell = a.chooseLine(true);
            if (!farewell.isEmpty()) {
                Player killer = e.getEntity().getKiller();
                String name =
                        killer != null && Bukkit.isOwnedByCurrentRegion(killer)
                                ? killer.getName()
                                : "";
                scene(a, speaker, voice(a.cfg, name, farewell));
            }
        }
        if (speaker != null)
            scene(
                    a,
                    speaker,
                    Component.text(
                            "已击败 "
                                    + a.cfg.name()
                                    + (a.protect()
                                            ? "，累计胜场 / Wins " + a.wins() + " · "
                                            : "，场地和核心箱已解锁。")
                                    + recallHint(a),
                            NamedTextColor.GOLD));
        lastGreeting.remove(a);
    }

    void command(Player p, String[] args) {
        if (!p.isOp() && !p.hasPermission("rosistructgpt.arena.admin")) {
            p.sendMessage("需要场地管理权限。");
            return;
        }
        p.getScheduler()
                .run(
                        plugin,
                        t -> {
                            try {
                                admin(p, args);
                            } catch (Exception ex) {
                                plugin.getLogger().log(Level.WARNING, "场地操作失败", ex);
                                p.sendMessage("场地操作失败，请查看控制台。");
                            }
                        },
                        null);
    }

    private void admin(Player p, String[] args) throws IOException {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
        Location l = p.getLocation();
        World w = p.getWorld();
        Encounter a = at(l);
        if (action.equals("create")) {
            Profile cfg = args.length == 3 ? profiles.get(args[2]) : null;
            if (cfg == null) {
                p.sendMessage("可用模板 " + profiles.keySet());
                return;
            }
            Encounter n = new Encounter(w.getUID(), point(l), cfg);
            if (w.getDifficulty() == Difficulty.PEACEFUL && !cfg.appearance().equals("MANNEQUIN")) {
                p.sendMessage("和平难度下无法创建敌对生物场地。");
                return;
            }
            if (!room(loc(n, w))) {
                p.sendMessage("首领脚下至头顶需要三格空间。");
                return;
            }
            if (!put(n, true)) {
                p.sendMessage("场地重叠，已取消。");
                return;
            }
            queue(n, w);
            p.sendMessage(
                    "已登记 "
                            + cfg.id()
                            + " · "
                            + n.center.text()
                            + " · 半径 "
                            + n.radius
                            + "，请离开首领脚下。");
            return;
        }
        if (a == null) {
            p.sendMessage("此处没有交互场地。/rosistructgpt arena create <模板> · " + profiles.keySet());
            return;
        }
        if (!owner(a, w)) {
            p.sendMessage("请先靠近场地中心。");
            return;
        }
        if (action.equals("limit")) {
            if (args.length != 3) {
                p.sendMessage("用法 /rosistructgpt arena limit <0|正整数|-1|default>");
                return;
            }
            Integer value = null;
            if (!args[2].equalsIgnoreCase("default")) {
                try {
                    value = Integer.valueOf(args[2]);
                } catch (NumberFormatException ex) {
                    p.sendMessage("上限请填 0、正整数、-1 或 default。");
                    return;
                }
                if (value < -1) {
                    p.sendMessage("上限不得低于 -1。");
                    return;
                }
            }
            a.setLimit(dir, value);
            p.sendMessage("本场地生效 · " + a.source() + " · " + a.quota());
            return;
        }
        if (action.equals("core") || action.equals("uncore")) {
            Block b = p.getTargetBlockExact(5);
            if (b == null
                    || !Bukkit.isOwnedByCurrentRegion(b)
                    || at(b.getLocation()) != a
                    || !(b.getState() instanceof org.bukkit.block.Container)) {
                p.sendMessage("请看向场地内 5 格以内的宝箱或容器。");
                return;
            }
            Point pos = point(b.getLocation());
            boolean add = action.equals("core");
            boolean changed = add ? a.core.add(pos) : a.core.remove(pos);
            if (changed)
                try {
                    a.save(dir, !a.locked());
                } catch (IOException ex) {
                    if (add) a.core.remove(pos);
                    else a.core.add(pos);
                    throw ex;
                }
            p.sendMessage((add ? "已指定核心箱 " : "已取消指定 ") + pos.text());
            return;
        }
        if (action.equals("remove")) {
            if (args.length != 3 || !args[2].equals("confirm")) {
                p.sendMessage("移除场地并解除保护，请输入 /rosistructgpt arena remove confirm");
                return;
            }
            synchronized (this) {
                Files.deleteIfExists(a.file(dir));
                sites.remove(a.key(), a);
                cells(a, false);
                lastGreeting.remove(a);
                prompts.entrySet().removeIf(entry -> entry.getValue().arena() == a);
            }
            var m = actors.get(a);
            if (m != null) m.getScheduler().run(plugin, t -> m.remove(), null);
            p.sendMessage("已移除当前交互场地，保留建筑。");
            return;
        }
        if (action.equals("reset")) {
            if (!a.locked()) {
                p.sendMessage("已通关。" + recallHint(a));
                return;
            }
            a.round.reset(false);
            var m = actors.get(a);
            if (m == null) queue(a, w);
            else m.getScheduler().run(plugin, t -> restore(a, m), null);
            p.sendMessage("已重置为等待对话。");
            return;
        }
        p.sendMessage(
                a.cfg.name()
                        + " · "
                        + a.cfg.mode()
                        + " · "
                        + a.round.phase
                        + " · 中心 "
                        + a.center.text()
                        + " · 半径 "
                        + a.radius
                        + " · 核心箱 "
                        + a.core.size()
                        + " · 实体 "
                        + (actors.containsKey(a) ? "已登记" : "无")
                        + " · "
                        + a.source()
                        + " · "
                        + a.quota());
    }

    Map<String, String> identify(UUID id) {
        var site = assigned.get(id);
        return site != null && site.round.phase == ACTIVE
                ? Map.of("detect", "encounter:" + site.cfg.id())
                : Map.of();
    }
}
