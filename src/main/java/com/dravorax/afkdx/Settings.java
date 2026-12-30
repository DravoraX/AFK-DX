package com.dravorax.afkdx;

import org.bukkit.*;
import org.bukkit.boss.*;

import java.util.*;
import java.util.function.Predicate;

record Settings(
        boolean banner,
        boolean spectators,
        boolean logRewards,
        int interval,
        Travel travel,
        Display display,
        Map<String, String> messages,
        Map<String, Profile> profiles,
        Map<String, Area> areas,
        Map<String, List<Area>> worlds,
        String defaultId) {
    record Travel(
            boolean enabled,
            int delay,
            boolean move,
            boolean damage,
            double tolerance,
            boolean safe) {}

    record Display(
            boolean bar,
            BarColor reward,
            BarColor travel,
            BarStyle style,
            boolean titles,
            boolean sounds,
            Set<Integer> reminders,
            boolean announce) {}

    record AreaDisplay(
            boolean bar,
            BarColor reward,
            BarColor travel,
            BarStyle style,
            Map<String, String> templates) {
        String template(String key, Map<String, String> defaults) {
            return templates.getOrDefault(key, defaults.get(key));
        }
    }

    record Tier(
            String id,
            String name,
            String permission,
            int priority,
            Map<Material, Integer> items,
            List<String> commands,
            String label) {
        boolean samePayout(Tier other) {
            return id.equals(other.id)
                    && permission.equals(other.permission)
                    && priority == other.priority
                    && items.equals(other.items)
                    && commands.equals(other.commands);
        }

        String summary() {
            if (!label.isBlank()) return label;
            var parts = new ArrayList<String>();
            items.forEach(
                    (item, count) ->
                            parts.add(
                                    count
                                            + "× "
                                            + item.name()
                                                    .toLowerCase(Locale.ROOT)
                                                    .replace('_', ' ')));
            if (!commands.isEmpty())
                parts.add(commands.size() + (commands.size() == 1 ? " bonus" : " bonuses"));
            return String.join(" + ", parts);
        }
    }

    record Profile(String id, String name, List<Tier> tiers) {
        boolean samePayouts(Profile other) {
            if (!id.equals(other.id) || tiers.size() != other.tiers.size()) return false;
            for (int i = 0; i < tiers.size(); i++)
                if (!tiers.get(i).samePayout(other.tiers.get(i))) return false;
            return true;
        }

        Tier select(Predicate<String> granted) {
            for (Tier t : tiers) if (t.permission.isEmpty() || granted.test(t.permission)) return t;
            throw new IllegalStateException("No fallback tier for " + id);
        }
    }

    record Point(String world, int x, int y, int z) {
        static Point at(Location loc) {
            return new Point(
                    loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        }

        List<Integer> coords() {
            return List.of(x, y, z);
        }
    }

    record Box(Point min, Point max) {
        static Box between(Point a, Point b) {
            if (!a.world.equals(b.world))
                throw new IllegalArgumentException("Choose both corners in the same world.");
            return new Box(
                    new Point(a.world, Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z)),
                    new Point(a.world, Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)));
        }

        boolean contains(int x, int y, int z) {
            return min.x <= x && x <= max.x && min.y <= y && y <= max.y && min.z <= z && z <= max.z;
        }

        boolean contains(Location l) {
            return min.world.equals(l.getWorld().getName())
                    && contains(l.getBlockX(), l.getBlockY(), l.getBlockZ());
        }
    }

    record Spawn(double x, double y, double z, float yaw, float pitch) {
        Location in(World w) {
            return new Location(w, x, y, z, yaw, pitch);
        }
    }

    record Area(
            String id,
            String name,
            AreaDisplay display,
            Box box,
            Profile profile,
            int priority,
            String permission,
            int interval,
            Spawn spawn) {
        // A cosmetic edit should never cost a player a countdown or a pending payout.
        boolean sameRules(Area other) {
            return this == other
                    || (other != null
                            && id.equals(other.id)
                            && box.equals(other.box)
                            && priority == other.priority
                            && permission.equals(other.permission)
                            && interval == other.interval
                            && Objects.equals(spawn, other.spawn)
                            && profile.samePayouts(other.profile));
        }

        boolean allows(Predicate<String> granted) {
            return permission.isEmpty() || granted.test(permission);
        }
    }

    Area at(Location loc) {
        return at(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    Area at(String world, int x, int y, int z) {
        for (Area a : worlds.getOrDefault(world, List.of())) if (a.box.contains(x, y, z)) return a;
        return null;
    }
}
