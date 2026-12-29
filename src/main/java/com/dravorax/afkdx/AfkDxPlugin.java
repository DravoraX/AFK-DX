package com.dravorax.afkdx;

import static com.dravorax.afkdx.Settings.*;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class AfkDxPlugin extends JavaPlugin {
    volatile Settings settings;
    Platform platform;
    Ui ui;
    Engine engine;
    Admin admin;
    private ConfigStore store;

    @Override
    public void onEnable() {
        store = new ConfigStore(getDataFolder().toPath());
        try {
            for (String file : ConfigStore.FILES)
                if (Files.notExists(store.root.resolve(file))) saveResource(file, false);
            settings = store.load();
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "Fix AFKDX configuration: " + ex.getMessage(), ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        platform = Platform.detect(this);
        ui = new Ui(this);
        engine = new Engine(this);
        admin = new Admin(this);
        getServer().getPluginManager().registerEvents(engine, this);
        getServer().getPluginManager().registerEvents(admin, this);
        platform.start(engine);
        getLogger()
                .info(
                        platform.regionized()
                                ? "Folia entity and region schedulers active"
                                : "Bukkit scheduler active");
        if (settings.banner()) {
            boolean lp = getServer().getPluginManager().isPluginEnabled("LuckPerms");
            String[] lines = {
                "&8  +---------------------------------------",
                "&8  | &b&l  AFK&d&lDX  &7/  &f"
                        + getDescription().getVersion()
                        + "  &8::  &aONLINE",
                "&8  |   &f"
                        + settings.areas().size()
                        + " areas  &8/  &f"
                        + settings.profiles().size()
                        + " profiles  &8/  &b"
                        + Ui.time(settings.interval()),
                "&8  |   &7Ranks  &8>  &f" + (lp ? "LuckPerms" : "Bukkit permissions"),
                "&8  +---------------------------------------"
            };
            for (String line : lines) getServer().getConsoleSender().sendMessage(Ui.color(line));
        }
        if (settings.areas().isEmpty())
            getLogger().info("Create your first area with /afkdx in game.");
    }

    @Override
    public void onDisable() {
        if (engine != null) engine.close();
        if (admin != null) admin.close();
    }

    synchronized void apply(Settings expected, Consumer<YamlConfiguration> edit) throws Exception {
        if (expected != settings)
            throw new IllegalArgumentException("Configuration changed. Please retry.");
        // Publish a complete snapshot. Each player reconciles it on their own tick.
        settings = edit == null ? store.load() : store.edit(edit);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("afkdx")) admin.execute(sender, args);
        else if (sender instanceof Player p) {
            String sub = args.length == 0 ? settings.defaultId() : args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "list", "help" -> {
                    ui.tell(p, "list");
                    boolean found = false;
                    for (Area a : settings.areas().values())
                        if (a.allows(p::hasPermission)) {
                            found = true;
                            Tier tier = a.profile().select(p::hasPermission);
                            String line =
                                    ui.text(
                                            "list-entry",
                                            "id",
                                            a.id(),
                                            "area",
                                            a.name(),
                                            "time",
                                            Ui.time(a.interval()),
                                            "reward",
                                            tier.summary(),
                                            "tier",
                                            tier.id());
                            p.sendMessage(line + (a.spawn() == null ? ui.text("walk-in") : ""));
                        }
                    if (!found) ui.info(p, "No accessible areas yet.");
                }
                case "status" -> engine.status(p);
                case "cancel" -> {
                    if (!engine.cancel(p, true)) ui.tell(p, "no-pending");
                }
                default -> engine.start(p, sub);
            }
        } else sender.sendMessage("Use /afkdx for administration.");
        return true;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String alias, String[] args) {
        var options = new ArrayList<String>();
        if (command.getName().equals("afkdx")) {
            if (!sender.hasPermission("afkdx.admin")) return List.of();
            if (args.length == 1) options.addAll(Admin.COMMANDS);
            if (args.length == 2 && Admin.AREA_COMMANDS.contains(args[0]))
                options.addAll(settings.areas().keySet());
            if (args.length == 3)
                switch (args[0]) {
                    case "profile", "create" -> options.addAll(settings.profiles().keySet());
                    case "remove" -> options.add("confirm");
                    case "interval" -> options.addAll(List.of("0", "60", "300", "3600"));
                }
        } else if (args.length == 1) {
            options.addAll(List.of("list", "status", "cancel"));
            for (Area a : settings.areas().values())
                if (a.allows(sender::hasPermission)) options.add(a.id());
        }
        String prefix = args.length > 0 ? args[args.length - 1].toLowerCase(Locale.ROOT) : "";
        return options.stream().filter(x -> x.startsWith(prefix)).toList();
    }
}
