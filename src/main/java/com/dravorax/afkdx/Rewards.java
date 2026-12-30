package com.dravorax.afkdx;

import static com.dravorax.afkdx.Settings.*;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;

import java.util.*;

final class Rewards {
    // Plan the entire bundle in detached storage. Do not touch armor, offhand or the world.
    static boolean fit(ItemStack[] slots, Map<Material, Integer> items, int limit) {
        for (var entry : items.entrySet()) {
            int left = entry.getValue();
            ItemStack sample = new ItemStack(entry.getKey());
            int max = Math.min(limit, sample.getMaxStackSize());
            for (int i = 0; i < slots.length && left > 0; i++) {
                ItemStack s = slots[i];
                if (s == null || s.getAmount() >= max || !s.isSimilar(sample)) continue;
                int add = Math.min(max - s.getAmount(), left);
                slots[i] = s.clone();
                slots[i].setAmount(s.getAmount() + add);
                left -= add;
            }
            for (int i = 0; i < slots.length && left > 0; i++) {
                if (slots[i] != null && !slots[i].getType().isAir()) continue;
                slots[i] = new ItemStack(entry.getKey(), Math.min(max, left));
                left -= slots[i].getAmount();
            }
            if (left > 0) return false;
        }
        return true;
    }

    static boolean items(Player p, Tier tier) {
        if (tier.items().isEmpty()) return true;
        var inventory = p.getInventory();
        var copy = inventory.getStorageContents().clone();
        if (!fit(copy, tier.items(), inventory.getMaxStackSize())) return false;
        inventory.setStorageContents(copy);
        return true;
    }

    // Capture all player data on the owner thread before scheduling console dispatch.
    static void finish(
            AfkDxPlugin plugin,
            Player p,
            Area area,
            Tier tier,
            java.util.function.Consumer<Boolean> done) {
        String name = p.getName();
        String uuid = p.getUniqueId().toString();
        if (tier.commands().isEmpty()) {
            log(plugin, area, tier, name, true);
            done.accept(true);
            return;
        }
        plugin.platform.global(
                () -> {
                    boolean success = dispatch(plugin, name, uuid, area, tier);
                    log(plugin, area, tier, name, success);
                    plugin.platform.reply(p, () -> done.accept(success));
                });
    }

    static String expand(String line, String name, String uuid, Area area, Tier tier) {
        return line.replace("{player}", name)
                .replace("{uuid}", uuid)
                .replace("{area}", area.id())
                .replace("{tier}", tier.id());
    }

    private static boolean dispatch(
            AfkDxPlugin plugin, String name, String uuid, Area area, Tier tier) {
        boolean ok = true;
        for (String line : tier.commands()) {
            String command = expand(line, name, uuid, area, tier);
            try {
                if (Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)) continue;
            } catch (RuntimeException ex) {
                plugin.getLogger().warning(ex.toString());
            }
            ok = false;
            plugin.getLogger()
                    .warning(
                            "Reward command failed for "
                                    + name
                                    + " in "
                                    + area.id()
                                    + ": "
                                    + command);
        }
        return ok;
    }

    private static void log(AfkDxPlugin plugin, Area area, Tier tier, String name, boolean ok) {
        if (plugin.settings.logRewards())
            plugin.getLogger()
                    .info(
                            "Reward "
                                    + area.id()
                                    + "/"
                                    + tier.id()
                                    + " -> "
                                    + name
                                    + " success="
                                    + ok);
    }
}
