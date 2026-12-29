package com.dravorax.afkdx;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.regex.Pattern;

final class Ui {
    private static final Pattern HEX = Pattern.compile("&#([a-fA-F0-9]{6})");
    private final AfkDxPlugin plugin;

    Ui(AfkDxPlugin plugin) {
        this.plugin = plugin;
    }

    static String color(String text) {
        return ChatColor.translateAlternateColorCodes(
                '&',
                HEX.matcher(text)
                        .replaceAll(
                                match -> {
                                    var out = new StringBuilder("§x");
                                    for (char c : match.group(1).toCharArray())
                                        out.append('§').append(c);
                                    return out.toString();
                                }));
    }

    static String time(int seconds) {
        int h = seconds / 3600, m = (seconds / 60) % 60, s = seconds % 60;
        return (h > 0 ? h + ":" : "") + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
    }

    String text(String key, Object... pairs) {
        String s = plugin.settings.messages().get(key);
        for (int i = 0; i < pairs.length; i += 2)
            s = s.replace("{" + pairs[i] + "}", String.valueOf(pairs[i + 1]));
        return color(s);
    }

    void tell(CommandSender p, String key, Object... pairs) {
        String s = text(key, pairs);
        if (!s.isEmpty()) p.sendMessage(text("prefix") + s);
    }

    void info(CommandSender p, String msg) {
        if (!(p instanceof Player)) {
            p.sendMessage(
                    "[AFKDX] "
                            + ChatColor.stripColor(color(msg)).replace('•', '/').replace('›', '>'));
            return;
        }
        p.sendMessage(text("prefix") + color("&#D9E4F7" + msg));
    }

    void sound(Player p, String id, float pitch) {
        if (plugin.settings.display().sounds()) p.playSound(p.getLocation(), id, 0.55f, pitch);
    }
}
