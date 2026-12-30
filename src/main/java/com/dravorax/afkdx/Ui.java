package com.dravorax.afkdx;

import static com.dravorax.afkdx.Settings.*;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Ui {
    private static final Pattern HEX = Pattern.compile("&#([a-fA-F0-9]{6})");
    private static final Pattern TOKEN = Pattern.compile("\\{([a-z_]+)\\}");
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

    // Expand only the template. Braces in names and summaries stay literal.
    static String format(String template, String player, Area area, Tier tier, int seconds) {
        return color(
                TOKEN.matcher(template)
                        .replaceAll(
                                m ->
                                        Matcher.quoteReplacement(
                                                switch (m.group(1)) {
                                                    case "player" -> player;
                                                    case "id" -> area.id();
                                                    case "area" -> area.name();
                                                    case "profile" -> area.profile().name();
                                                    case "tier" -> tier.name();
                                                    case "tier_id" -> tier.id();
                                                    case "time" -> time(seconds);
                                                    case "seconds" -> Integer.toString(seconds);
                                                    case "interval" -> time(area.interval());
                                                    case "reward" -> tier.summary();
                                                    default -> m.group();
                                                })));
    }

    String areaText(Player p, String key, Area area, Tier tier, int seconds) {
        return format(
                area.display().template(key, plugin.settings.messages()),
                p.getName(),
                area,
                tier,
                seconds);
    }

    void areaMessage(Player p, String key, Area area, Tier tier, int seconds) {
        String line = areaText(p, key, area, tier, seconds);
        if (!line.isEmpty()) p.sendMessage(text("prefix") + line);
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
