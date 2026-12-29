package com.dravorax.afkdx;

import static com.dravorax.afkdx.Settings.*;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.boss.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

final class Engine implements Listener, Runnable {
    private final AfkDxPlugin plugin;
    private final Ui ui;
    private final Map<UUID, Stay> stays = new ConcurrentHashMap<>();
    private final Map<UUID, Trip> trips = new ConcurrentHashMap<>();
    private int phase;

    Engine(AfkDxPlugin plugin) {
        this.plugin = plugin;
        ui = plugin.ui;
    }

    private static class Countdown {
        volatile Area area;
        Settings snapshot;
        final Timer timer;
        final BossBar bar;
        int last = -1;

        Countdown(Area area, Timer timer, BossBar bar) {
            this.area = area;
            this.timer = timer;
            this.bar = bar;
        }

        void close() {
            if (bar != null) bar.removeAll();
        }

        void render(String title, long now) {
            if (bar == null) return;
            if (!title.equals(bar.getTitle())) bar.setTitle(title);
            bar.setProgress(timer.progress(now));
        }
    }

    private static final class Stay extends Countdown {
        long retry;
        boolean full;

        Stay(Area area, long now, BossBar bar) {
            super(area, new Timer(now, area.interval()), bar);
        }
    }

    private static final class Trip extends Countdown {
        final Location origin;
        boolean checking, committing;

        Trip(Area area, Timer timer, BossBar bar, Location origin) {
            super(area, timer, bar);
            this.origin = origin;
        }
    }

    private BossBar bar(Player player, BarColor color) {
        var d = plugin.settings.display();
        if (!d.bar()) return null;
        BossBar bar = Bukkit.createBossBar("", color, d.style());
        bar.setProgress(0);
        bar.addPlayer(player);
        return bar;
    }

    @Override
    public void run() {
        boolean scan = (phase++ & 3) == 0;
        if (stays.isEmpty() && trips.isEmpty() && (!scan || plugin.settings.areas().isEmpty()))
            return;
        for (Player p : Bukkit.getOnlinePlayers()) tick(p, scan);
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        plugin.platform.joined(e.getPlayer(), this);
    }

    // Called only by the owning player thread (or the main thread on Bukkit).
    void tick(Player player, boolean scan) {
        UUID id = player.getUniqueId();
        try {
            Trip trip = trips.get(id);
            if (trip != null && !trip.committing) travel(player, trip, System.nanoTime());
            if ((!scan || plugin.settings.areas().isEmpty()) && !stays.containsKey(id)) return;
            if (player.isOnline()) update(player, System.nanoTime());
        } catch (RuntimeException e) {
            clear(player);
            plugin.getLogger().log(Level.SEVERE, "AFK update failed for " + id, e);
        }
    }

    private static boolean sameDisplay(Settings previous, Settings next) {
        return previous == next
                || (previous.display().equals(next.display())
                        && previous.messages().equals(next.messages()));
    }

    private void update(Player p, long now) {
        Settings settings = plugin.settings;
        UUID id = p.getUniqueId();
        Stay s = stays.get(id);
        Area area = settings.at(p.getLocation());
        if (area == null
                || p.isDead()
                || (!settings.spectators() && p.getGameMode() == GameMode.SPECTATOR)
                || !p.hasPermission("afkdx.earn")
                || !area.allows(p::hasPermission)) {
            leave(p, true);
            return;
        }
        if (s != null
                && s.snapshot != settings
                && s.area.equals(area)
                && sameDisplay(s.snapshot, settings)) {
            s.area = area;
            s.snapshot = settings;
        }
        if (s == null || s.snapshot != settings || s.area != area) {
            leave(p, false);
            s = new Stay(area, now, bar(p, settings.display().reward()));
            s.snapshot = settings;
            stays.put(id, s);
            if (settings.display().announce()) describe(p, "enter", s, now);
        }
        int seconds = s.timer.remaining(now);
        if (seconds == 0 && (!s.full || now - s.retry >= 0)) {
            Tier tier = area.profile().select(p::hasPermission);
            // Reserve this cycle first. Console commands may teleport, disconnect or reload.
            s.timer.restart(now);
            if (!Rewards.items(p, tier)) {
                s.timer.restart(now - area.interval() * Timer.SECOND);
                if (!s.full) ui.tell(p, "full");
                s.full = true;
                s.retry = now + 2 * Timer.SECOND;
            } else {
                s.full = false;
                Rewards.finish(
                        plugin,
                        p,
                        area,
                        tier,
                        success -> {
                            if (!p.isOnline()) return;
                            if (success) {
                                ui.tell(
                                        p,
                                        "reward",
                                        "area",
                                        area.name(),
                                        "tier",
                                        tier.id(),
                                        "reward",
                                        tier.summary());
                                ui.sound(p, "entity.player.levelup", 1.35f);
                            } else ui.tell(p, "partial");
                        });
                if (stays.get(id) != s) return;
                seconds = area.interval();
                s.last = -1;
            }
        }
        if (s.last != seconds) {
            if (s.last != -1 && settings.display().reminders().contains(seconds))
                describe(p, "reminder", s, now);
            if (s.bar != null)
                s.render(s.full ? ui.text("full-bar") : description(p, "reward-bar", s, now), now);
            s.last = seconds;
        } else if (s.bar != null && !s.full) s.bar.setProgress(s.timer.progress(now));
    }

    private String description(Player p, String key, Stay s, long now) {
        Tier tier = s.area.profile().select(p::hasPermission);
        return ui.text(
                key,
                "area",
                s.area.name(),
                "tier",
                tier.id(),
                "time",
                Ui.time(s.timer.remaining(now)),
                "reward",
                plugin.settings.messages().get(key).contains("{reward}") ? tier.summary() : "");
    }

    private void describe(Player p, String key, Stay s, long now) {
        String line = description(p, key, s, now);
        if (!line.isEmpty()) p.sendMessage(ui.text("prefix") + line);
    }

    void status(Player p) {
        Stay s = stays.get(p.getUniqueId());
        if (s == null) ui.tell(p, "idle");
        else if (s.full) ui.tell(p, "full");
        else describe(p, "status", s, System.nanoTime());
    }

    int count(Area a) {
        return (int) stays.values().stream().filter(s -> s.area == a).count();
    }

    void start(Player p, String id) {
        Settings settings = plugin.settings;
        Area area = settings.areas().get(id);
        if (!settings.travel().enabled()) {
            ui.tell(p, "disabled");
            return;
        }
        if (trips.containsKey(p.getUniqueId())) {
            ui.tell(p, "busy");
            return;
        }
        if (area == null || !area.allows(p::hasPermission) || area.spawn() == null) {
            ui.tell(p, "missing");
            return;
        }
        int delay = p.hasPermission("afkdx.instant") ? 0 : settings.travel().delay();
        long now = System.nanoTime();
        Trip trip =
                new Trip(
                        area,
                        new Timer(now, delay),
                        delay == 0 ? null : bar(p, settings.display().travel()),
                        p.getLocation());
        trip.snapshot = settings;
        trips.put(p.getUniqueId(), trip);
        if (delay > 0) ui.tell(p, "travel-start", "area", area.name(), "seconds", delay);
        travel(p, trip, now);
    }

    private boolean moved(Trip t, Location to) {
        var options = plugin.settings.travel();
        return t.origin.getWorld() != to.getWorld()
                || (options.move()
                        && t.origin.distanceSquared(to)
                                > options.tolerance() * options.tolerance());
    }

    private boolean valid(Player p, Trip t) {
        Settings current = plugin.settings;
        if (current != t.snapshot) {
            if (!current.travel().equals(t.snapshot.travel())
                    || !sameDisplay(t.snapshot, current)
                    || !t.area.equals(current.areas().get(t.area.id()))) return false;
            t.area = current.areas().get(t.area.id());
            t.snapshot = current;
        }
        return p.isOnline()
                && !p.isDead()
                && p.hasPermission("afkdx.use")
                && t.area.allows(p::hasPermission)
                && !moved(t, p.getLocation());
    }

    private void travel(Player p, Trip t, long now) {
        if (!valid(p, t)) {
            cancel(p, true);
            return;
        }
        if (t.checking) return;
        int left = t.timer.remaining(now);
        if (left == 0) {
            World world = Bukkit.getWorld(t.area.box().min().world());
            if (world == null) {
                fail(p, t, null);
                return;
            }
            Location dest = t.area.spawn().in(world);
            t.checking = true;
            t.close();
            if (t.last > 0 && t.snapshot.display().titles()) p.resetTitle();
            t.last = -1;
            try {
                plugin.platform.check(
                        p,
                        dest,
                        () -> safe(dest),
                        safe -> {
                            if (trips.get(p.getUniqueId()) != t) return;
                            if (!valid(p, t)) {
                                cancel(p, true);
                                return;
                            }
                            if (!safe) {
                                fail(p, t, null);
                                return;
                            }
                            t.committing = true;
                            try {
                                plugin.platform.teleport(p, dest, ok -> arrived(p, t, ok));
                            } catch (RuntimeException e) {
                                fail(p, t, e);
                            }
                        });
            } catch (RuntimeException e) {
                fail(p, t, e);
            }
            return;
        }
        if (left == t.last) return;
        t.last = left;
        String name = t.area.name();
        t.render(ui.text("travel-bar", "area", name, "seconds", left), now);
        if (plugin.settings.display().titles())
            p.sendTitle(
                    ui.text("travel-title", "area", name, "seconds", left),
                    ui.text("travel-subtitle", "area", name, "seconds", left),
                    1,
                    18,
                    1);
        else if (t.bar == null) ui.info(p, ui.text("travel-bar", "area", name, "seconds", left));
        ui.sound(p, "block.note_block.chime", 1.0f + 0.1f * (5 - Math.min(left, 5)));
    }

    private void fail(Player p, Trip t, Throwable reason) {
        if (reason != null) plugin.getLogger().log(Level.WARNING, "Teleport failed", reason);
        if (!trips.remove(p.getUniqueId(), t)) return;
        t.close();
        ui.tell(p, "unsafe");
    }

    private void arrived(Player p, Trip t, boolean ok) {
        if (!trips.remove(p.getUniqueId(), t) || !p.isOnline()) return;
        if (!ok || !t.area.equals(plugin.settings.at(p.getLocation()))) {
            ui.tell(p, "unsafe");
            return;
        }
        ui.tell(p, "arrived", "area", t.area.name());
        ui.sound(p, "entity.enderman.teleport", 1.25f);
        update(p, System.nanoTime());
    }

    boolean safe(Location loc) {
        if (!plugin.platform.owns(loc)) return false;
        World world = loc.getWorld();
        if (loc.getY() <= world.getMinHeight()
                || loc.getY() + 1.8 > world.getMaxHeight()
                || !world.getWorldBorder().isInside(loc)) return false;
        if (!plugin.settings.travel().safe()) return true;
        Block floor = loc.getBlock().getRelative(0, -1, 0);
        if (!floor.getType().isSolid() || hazard(floor)) return false;
        for (double x : new double[] {-0.299, 0.299})
            for (double z : new double[] {-0.299, 0.299}) {
                for (int y = loc.getBlockY(); y <= Math.floor(loc.getY() + 1.799); y++) {
                    Block b =
                            world.getBlockAt(
                                    (int) Math.floor(loc.getX() + x),
                                    y,
                                    (int) Math.floor(loc.getZ() + z));
                    if (!b.isPassable() || b.isLiquid() || hazard(b)) return false;
                }
            }
        return true;
    }

    private boolean hazard(Block b) {
        return switch (b.getType().name()) {
            case "MAGMA_BLOCK",
                    "CACTUS",
                    "CAMPFIRE",
                    "SOUL_CAMPFIRE",
                    "FIRE",
                    "SOUL_FIRE",
                    "SWEET_BERRY_BUSH",
                    "WITHER_ROSE",
                    "POWDER_SNOW",
                    "END_PORTAL",
                    "NETHER_PORTAL",
                    "LAVA",
                    "POINTED_DRIPSTONE" ->
                    true;
            default -> false;
        };
    }

    boolean cancel(Player p, boolean announce) {
        Trip t = trips.get(p.getUniqueId());
        if (t == null || t.committing || !trips.remove(p.getUniqueId(), t)) return false;
        t.close();
        if (t.last > 0 && t.snapshot.display().titles()) p.resetTitle();
        if (announce) ui.tell(p, "cancel");
        return true;
    }

    private void leave(Player p, boolean announce) {
        Stay s = stays.remove(p.getUniqueId());
        if (s == null) return;
        s.close();
        if (announce && plugin.settings.display().announce())
            ui.tell(p, "leave", "area", s.area.name());
    }

    void clear(Player p) {
        Trip trip = trips.remove(p.getUniqueId());
        if (trip != null) {
            trip.close();
            if (trip.last > 0 && trip.snapshot.display().titles()) p.resetTitle();
        }
        leave(p, false);
    }

    void close() {
        if (!plugin.platform.regionized()) for (Player p : Bukkit.getOnlinePlayers()) clear(p);
        stays.values().forEach(Countdown::close);
        trips.values().forEach(Countdown::close);
        stays.clear();
        trips.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void move(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        Location to = e.getTo();
        if (to == null) return;
        Trip trip = trips.get(p.getUniqueId());
        if (trip != null && moved(trip, to)) cancel(p, true);
        Stay s = stays.get(p.getUniqueId());
        if (s == null) return;
        Location from = e.getFrom();
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()
                && from.getWorld() == to.getWorld()) return;
        if (!s.area.equals(plugin.settings.at(to))) leave(p, true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent e) {
        cancel(e.getPlayer(), true);
        move(e);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        if (plugin.settings.travel().damage()
                && e.getEntity() instanceof Player p
                && e.getFinalDamage() > 0) cancel(p, true);
    }

    @EventHandler
    public void death(PlayerDeathEvent e) {
        clear(e.getEntity());
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        clear(e.getPlayer());
    }
}
