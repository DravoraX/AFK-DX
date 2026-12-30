package com.dravorax.afkdx;

import static com.dravorax.afkdx.Settings.*;

import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

final class Admin implements Listener {
    static final List<String> AREA_COMMANDS =
            List.of(
                    "setspawn",
                    "default",
                    "profile",
                    "interval",
                    "resize",
                    "remove",
                    "edit",
                    "rename",
                    "color",
                    "preview");
    static final List<String> COMMANDS =
            List.of(
                    "gui",
                    "help",
                    "wand",
                    "pos1",
                    "pos2",
                    "create",
                    "rename",
                    "color",
                    "preview",
                    "edit",
                    "resize",
                    "setspawn",
                    "default",
                    "profile",
                    "interval",
                    "remove",
                    "reload",
                    "list");
    private final AfkDxPlugin plugin;
    private final Ui ui;
    private final NamespacedKey wandKey;
    private final Map<UUID, Selection> selections = new java.util.concurrent.ConcurrentHashMap<>();

    private static final class Selection {
        Point first, second;

        Box box() {
            if (first == null || second == null)
                throw new IllegalArgumentException(
                        "Select both corners with /afkdx wand or pos1 and pos2.");
            return Box.between(first, second);
        }
    }

    Admin(AfkDxPlugin plugin) {
        this.plugin = plugin;
        ui = plugin.ui;
        wandKey = new NamespacedKey(plugin, "wand");
    }

    private void select(Player p, int corner, Location loc) {
        var s = selections.computeIfAbsent(p.getUniqueId(), k -> new Selection());
        Point point = Point.at(loc);
        if (corner == 1) s.first = point;
        else s.second = point;
        ui.info(p, "&#78F5CCCorner " + corner + " &8• &f" + point.world() + " " + point.coords());
        if (s.first != null && s.second != null)
            ui.info(p, "Use &f/afkdx create <id> [profile] &7or &f/afkdx");
        ui.sound(p, "block.amethyst_block.chime", corner == 1 ? 1f : 1.5f);
    }

    @EventHandler
    public void interact(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND
                || e.getClickedBlock() == null
                || !e.hasItem()
                || e.getItem().getType() != Material.BLAZE_ROD
                || !e.getPlayer().hasPermission("afkdx.admin")
                || !e.getItem()
                        .getItemMeta()
                        .getPersistentDataContainer()
                        .has(wandKey, PersistentDataType.BYTE)) return;
        e.setCancelled(true);
        select(
                e.getPlayer(),
                e.getAction() == Action.LEFT_CLICK_BLOCK ? 1 : 2,
                e.getClickedBlock().getLocation().add(0, 1, 0));
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        selections.remove(e.getPlayer().getUniqueId());
    }

    void execute(CommandSender sender, String... args) {
        if (!sender.hasPermission("afkdx.admin")) return;
        try {
            String sub = args.length == 0 ? "gui" : args[0].toLowerCase(Locale.ROOT);
            Settings cfg = plugin.settings;
            switch (sub) {
                case "rename", "color", "preview" -> {
                    presentation(sender, cfg, sub, args);
                    return;
                }
                case "reload" -> {
                    plugin.apply(cfg, null);
                    ui.info(
                            sender,
                            "&#78F5CCReloaded &f"
                                    + plugin.settings.areas().size()
                                    + " areas &8• &f"
                                    + plugin.settings.profiles().size()
                                    + " profiles.");
                    return;
                }
                case "list" -> {
                    ui.info(sender, "Profiles &8› &f" + String.join(", ", cfg.profiles().keySet()));
                    for (Area a : cfg.areas().values())
                        ui.info(
                                sender,
                                a.id()
                                        + " &8• &f"
                                        + a.name()
                                        + " &8• &f"
                                        + a.box().min().world()
                                        + " &8• &f"
                                        + a.profile().id()
                                        + " &8• &f"
                                        + Ui.time(a.interval())
                                        + (a.spawn() == null ? " &6walk-in" : " &ateleport"));
                    return;
                }
                case "help" -> {
                    help(sender);
                    return;
                }
            }
            if (!(sender instanceof Player p)) {
                help(sender);
                return;
            }
            switch (sub) {
                case "gui" -> home(p, 0);
                case "wand" -> {
                    ItemStack item =
                            icon(
                                    Material.BLAZE_ROD,
                                    "&#78F5CC&lᴀғᴋ &#BCA8FF&lѕᴇʟᴇᴄᴛᴏʀ",
                                    "&7Left click  &fFirst corner",
                                    "&7Right click  &fSecond corner",
                                    "&7Selects the block above each click.");
                    var meta = item.getItemMeta();
                    meta.getPersistentDataContainer()
                            .set(wandKey, PersistentDataType.BYTE, (byte) 1);
                    item.setItemMeta(meta);
                    if (!p.getInventory().addItem(item).isEmpty())
                        throw new IllegalArgumentException("Free one inventory slot first.");
                    ui.info(
                            p,
                            "Left and right click opposite floor corners, then &f/afkdx create"
                                    + " <id>");
                }
                case "pos1", "pos2" -> select(p, sub.equals("pos1") ? 1 : 2, p.getLocation());
                case "create",
                        "resize",
                        "setspawn",
                        "profile",
                        "interval",
                        "default",
                        "remove",
                        "edit" ->
                        modify(p, sub, args);
                default -> help(p);
            }
        } catch (Exception ex) {
            ui.info(sender, "&#FFB687" + ex.getMessage());
            if (!(ex instanceof IllegalArgumentException))
                plugin.getLogger().warning("Could not apply change: " + ex);
        }
    }

    private void presentation(CommandSender sender, Settings cfg, String sub, String[] args)
            throws Exception {
        String usage =
                "/afkdx "
                        + sub
                        + " <area> "
                        + switch (sub) {
                            case "rename" -> "<display name...>";
                            case "color" -> "<color|default>";
                            default -> "[tier]";
                        };
        if (args.length < 2 || (!sub.equals("preview") && args.length < 3))
            throw new IllegalArgumentException(usage);
        String id = args[1].toLowerCase(Locale.ROOT);
        Area a = cfg.areas().get(id);
        if (a == null) throw new IllegalArgumentException("Unknown area: " + id);
        String path = "areas." + id;
        if (sub.equals("rename")) {
            String name = String.join(" ", Arrays.copyOfRange(args, 2, args.length)).strip();
            plugin.apply(
                    cfg,
                    doc -> {
                        doc.set(path + ".display-name", name);
                        doc.set(path + ".name", null);
                    });
            ui.info(sender, "&#78F5CC" + id + " &8› &f" + name);
        } else if (sub.equals("color")) {
            String value =
                    args[2].equalsIgnoreCase("default") ? null : args[2].toUpperCase(Locale.ROOT);
            plugin.apply(cfg, doc -> doc.set(path + ".display.reward-color", value));
            ui.info(
                    sender,
                    "&#78F5CC"
                            + id
                            + " &8• &fReward bar &8› &f"
                            + (value == null ? "default" : value));
        } else {
            Tier tier =
                    args.length > 2
                            ? a.profile().tiers().stream()
                                    .filter(t -> t.id().equalsIgnoreCase(args[2]))
                                    .findFirst()
                                    .orElseThrow(
                                            () ->
                                                    new IllegalArgumentException(
                                                            "Choose a tier: "
                                                                    + a.profile().tiers().stream()
                                                                            .map(Tier::id)
                                                                            .toList()))
                            : a.profile().select(sender::hasPermission);
            String name = sender instanceof Player p ? p.getName() : "<player>";
            String uuid = sender instanceof Player p ? p.getUniqueId().toString() : "<uuid>";
            ui.info(
                    sender,
                    "&#78F5CC&lᴘʀᴇᴠɪᴇᴡ &8• &f"
                            + a.profile().id()
                            + " / "
                            + tier.id()
                            + " &8• &7No rewards given");
            String title =
                    Ui.format(
                            a.display().template("reward-bar", cfg.messages()),
                            name,
                            a,
                            tier,
                            a.interval());
            ui.info(
                    sender,
                    (a.display().bar() ? a.display().reward().name() : "BAR OFF")
                            + " &8› &r"
                            + title);
            ui.info(sender, "&7Reward &8› &f" + tier.summary());
            tier.items()
                    .forEach(
                            (item, count) ->
                                    ui.info(sender, "&7Item &8› &f" + count + " × " + item.name()));
            int i = 0;
            for (String line : tier.commands())
                sender.sendMessage(
                        Ui.color("&7Command " + (++i) + " &8› &f")
                                + Rewards.expand(line, name, uuid, a, tier));
        }
    }

    private void help(CommandSender p) {
        ui.info(p, "&#78F5CC&lѕᴇᴛᴜᴘ  &8•  &f/afkdx &7opens the dashboard");
        for (String line :
                List.of(
                        "wand &7or &fpos1 &7and &fpos2 &7at opposite corners",
                        "create <id> [profile]",
                        "rename <id> <display name...>",
                        "color <id> <color|default>",
                        "preview <id> [tier] &7(no payout)",
                        "setspawn <id> &7while inside",
                        "default <id> &7sets /afk",
                        "edit <id> &7or &fresize <id>",
                        "profile <id> <profile>",
                        "interval <id> <seconds> &7(0 inherits)",
                        "remove <id> confirm",
                        "list &7or &freload")) p.sendMessage(Ui.color(" &8› &f/afkdx " + line));
    }

    private void modify(Player p, String sub, String[] args) throws Exception {
        if (args.length < 2)
            throw new IllegalArgumentException("/afkdx " + sub + " <area> — see /afkdx help");
        String id = args[1].toLowerCase(Locale.ROOT);
        ConfigStore.areaId(id);
        Settings cfg = plugin.settings;
        Area a = cfg.areas().get(id);
        String path = "areas." + id;
        if (!sub.equals("create") && a == null)
            throw new IllegalArgumentException("Unknown area: " + id);
        String value = args.length >= 3 ? args[2] : "";
        switch (sub) {
            case "edit" -> {
                detail(p, a);
                return;
            }
            case "create", "resize" -> {
                if (sub.equals("create") && a != null)
                    throw new IllegalArgumentException("Area already exists.");
                Box box = selections.getOrDefault(p.getUniqueId(), new Selection()).box();
                String profile =
                        value.isEmpty() ? cfg.profiles().keySet().iterator().next() : value;
                if (a != null
                        && a.spawn() != null
                        && !a.box().min().world().equals(box.min().world()))
                    throw new IllegalArgumentException(
                            "Cannot move an area with a spawn across worlds.");
                plugin.apply(
                        cfg,
                        doc -> {
                            doc.set(path + ".world", box.min().world());
                            doc.set(path + ".min", box.min().coords());
                            doc.set(path + ".max", box.max().coords());
                            if (a == null) {
                                doc.set(path + ".display-name", id);
                                doc.set(path + ".profile", profile);
                                doc.set(path + ".permission", "");
                                doc.set(path + ".priority", 0);
                                doc.set(path + ".interval-seconds", 0);
                                if (cfg.areas().isEmpty()) doc.set("default-area", id);
                            }
                        });
                selections.remove(p.getUniqueId());
            }
            case "setspawn" -> {
                Location loc = p.getLocation();
                if (cfg.at(loc) != a || !plugin.engine.safe(loc))
                    throw new IllegalArgumentException(
                            "Stand on a safe, full block inside " + id + " with clear headroom.");
                plugin.apply(
                        cfg,
                        doc ->
                                doc.set(
                                        path + ".spawn",
                                        List.of(
                                                loc.getX(),
                                                loc.getY(),
                                                loc.getZ(),
                                                loc.getYaw(),
                                                loc.getPitch())));
            }
            case "default" -> {
                if (a.spawn() == null) throw new IllegalArgumentException("Set a spawn first.");
                plugin.apply(cfg, doc -> doc.set("default-area", id));
            }
            case "profile" -> {
                if (!cfg.profiles().containsKey(value))
                    throw new IllegalArgumentException("Choose: " + cfg.profiles().keySet());
                plugin.apply(cfg, doc -> doc.set(path + ".profile", value));
            }
            case "interval" -> {
                if (!value.matches("[0-9]{1,6}"))
                    throw new IllegalArgumentException("Enter seconds from 0 to 604800.");
                plugin.apply(
                        cfg, doc -> doc.set(path + ".interval-seconds", Integer.parseInt(value)));
            }
            case "remove" -> {
                if (!value.equals("confirm"))
                    throw new IllegalArgumentException("/afkdx remove " + id + " confirm");
                plugin.apply(
                        cfg,
                        doc -> {
                            doc.set(path, null);
                            if (id.equals(cfg.defaultId()))
                                doc.set(
                                        "default-area",
                                        cfg.areas().values().stream()
                                                .filter(
                                                        other ->
                                                                other != a && other.spawn() != null)
                                                .map(Area::id)
                                                .findFirst()
                                                .orElse(""));
                        });
            }
        }
        ui.info(p, "&#78F5CCSaved &f" + id + " &8• &7" + sub);
        if (sub.equals("create")) ui.info(p, "Stand inside and use &f/afkdx setspawn " + id);
        ui.sound(p, "block.amethyst_block.chime", 1.4f);
    }

    private static ItemStack icon(Material m, String label, String... lore) {
        var stack = new ItemStack(m);
        var meta = stack.getItemMeta();
        meta.setDisplayName(Ui.color(label));
        meta.setLore(Arrays.stream(lore).map(Ui::color).toList());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        stack.setItemMeta(meta);
        return stack;
    }

    private static final class Menu implements InventoryHolder {
        final Inventory inv;
        final Settings snapshot;
        final Map<Integer, Runnable> actions = new HashMap<>();

        Menu(Settings cfg, String title, int rows) {
            snapshot = cfg;
            inv = Bukkit.createInventory(this, rows * 9, Ui.color("&8ᴀғᴋᴅx  &7/  &8" + title));
            var border = icon(Material.GRAY_STAINED_GLASS_PANE, " ");
            for (int i = 0; i < inv.getSize(); i++)
                if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8)
                    inv.setItem(i, border);
        }

        void button(int slot, ItemStack icon, Runnable action) {
            inv.setItem(slot, icon);
            actions.put(slot, action);
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private void home(Player p, int page) {
        var cfg = plugin.settings;
        var all = new ArrayList<>(cfg.areas().values());
        var m = new Menu(cfg, "ᴀʀᴇᴀѕ  " + (page + 1), 6);
        m.inv.setItem(
                4,
                icon(
                        Material.BEACON,
                        "&#78F5CC&lᴀғᴋ ᴄᴏɴᴛʀᴏʟ",
                        "&7Areas  &f" + all.size(),
                        "&7Profiles  &f" + cfg.profiles().size(),
                        "&7Base time  &f" + Ui.time(cfg.interval())));
        for (int i = 0; i < 28 && page * 28 + i < all.size(); i++) {
            Area a = all.get(page * 28 + i);
            boolean def = a.id().equals(cfg.defaultId());
            m.button(
                    10 + i + i / 7,
                    icon(
                            def ? Material.NETHER_STAR : Material.ENDER_PEARL,
                            "&#78F5CC&l" + a.name() + (def ? " &e★" : ""),
                            "&7ID  &f" + a.id(),
                            "&7World  &f" + a.box().min().world(),
                            "&7Profile  &#BFAAFF"
                                    + a.profile().name()
                                    + " &8• &f"
                                    + Ui.time(a.interval()),
                            "&7Earning  &f" + plugin.engine.count(a),
                            a.spawn() == null ? "&#FFCD85Walk-in only" : "&#78F5CCTeleport ready",
                            "",
                            "&fClick to manage  &#78F5CC›"),
                    () -> detail(p, a));
        }
        if (page > 0) m.button(45, icon(Material.ARROW, "&fPrevious"), () -> home(p, page - 1));
        if ((page + 1) * 28 < all.size())
            m.button(53, icon(Material.ARROW, "&fNext"), () -> home(p, page + 1));
        m.button(
                47,
                icon(
                        Material.BLAZE_ROD,
                        "&#BFAAFF&lѕᴇʟᴇᴄᴛᴏʀ",
                        "&7Click to receive a selection wand."),
                () -> {
                    p.closeInventory();
                    execute(p, "wand");
                });
        Selection s = selections.getOrDefault(p.getUniqueId(), new Selection());
        m.button(
                49,
                icon(
                        Material.LIME_DYE,
                        "&#78F5CC&lɴᴇᴡ ᴀʀᴇᴀ",
                        "&7Corner 1  &f" + (s.first == null ? "—" : s.first.coords()),
                        "&7Corner 2  &f" + (s.second == null ? "—" : s.second.coords()),
                        "",
                        "&fClick to create with an automatic ID.",
                        "&7For a name use /afkdx create <id>"),
                () -> {
                    int n = 1;
                    while (cfg.areas().containsKey("zone-" + n)) n++;
                    String id = "zone-" + n;
                    execute(p, "create", id);
                    Area a = plugin.settings.areas().get(id);
                    if (a != null) detail(p, a);
                    else p.closeInventory();
                });
        m.button(
                51,
                icon(Material.REPEATER, "&#FFCD85&lʀᴇʟᴏᴀᴅ", "&7Validate and load YAML files."),
                () -> {
                    execute(p, "reload");
                    home(p, 0);
                });
        p.openInventory(m.inv);
    }

    private void detail(Player p, Area a) {
        var cfg = plugin.settings;
        var m = new Menu(cfg, "ᴇᴅɪᴛ", 5);
        String id = a.id();
        var profiles = new ArrayList<>(cfg.profiles().keySet());
        String next = profiles.get((profiles.indexOf(a.profile().id()) + 1) % profiles.size());
        m.inv.setItem(
                4,
                icon(
                        Material.BEACON,
                        "&#78F5CC&l" + a.name(),
                        "&7ID  &f" + id,
                        "&7World  &f" + a.box().min().world(),
                        "&7From  &f" + a.box().min().coords(),
                        "&7To  &f" + a.box().max().coords()));
        m.button(
                11,
                icon(
                        Material.COMPASS,
                        "&#78F5CC&lѕᴇᴛ ѕᴘᴀᴡɴ",
                        "&7Use your current position and view.",
                        "&7Stand inside the area first."),
                () -> refresh(p, id, "setspawn", ""));
        List<String> lore = new ArrayList<>();
        for (Tier tier : a.profile().tiers())
            lore.add("&f" + tier.name() + " &8› &7" + tier.summary());
        lore.add("");
        lore.add("&fClick to switch to &#78F5CC" + next);
        m.button(
                13,
                icon(
                        Material.CHEST,
                        "&#BFAAFF&l" + a.profile().name(),
                        lore.toArray(String[]::new)),
                () -> refresh(p, id, "profile", next));
        m.button(
                15,
                icon(
                        Material.NETHER_STAR,
                        "&#FFCD85&lᴍᴀᴋᴇ ᴅᴇғᴀᴜʟᴛ",
                        "&7Use for /afk without an area."),
                () -> refresh(p, id, "default", ""));
        m.button(
                19,
                icon(
                        Material.NAME_TAG,
                        "&#78F5CC&lᴅɪѕᴘʟᴀʏ ɴᴀᴍᴇ",
                        "&f" + a.name(),
                        "&7Click for the rename command."),
                () -> {
                    p.closeInventory();
                    ui.info(p, "&f/afkdx rename " + id + " <display name...>");
                    ui.info(p, "&7Example &8› &f/afkdx rename " + id + " &bCloud Garden");
                });
        m.button(
                22,
                icon(
                        Material.WRITABLE_BOOK,
                        "&#78F5CC&lᴘʀᴇᴠɪᴇᴡ",
                        "&7See your boss bar, items and commands.",
                        "&7Gives no rewards."),
                () -> {
                    p.closeInventory();
                    execute(p, "preview", id);
                });
        var colors = BarColor.values();
        String nextColor = colors[(a.display().reward().ordinal() + 1) % colors.length].name();
        m.button(
                25,
                icon(
                        Material.GLOW_INK_SAC,
                        "&#BFAAFF&lʀᴇᴡᴀʀᴅ ʙᴀʀ",
                        "&7Color  &f" + a.display().reward(),
                        "&7Click for  &f" + nextColor,
                        "&7Reset  &f/afkdx color " + id + " default"),
                () -> refresh(p, id, "color", nextColor));
        m.button(
                21,
                icon(
                        Material.SPYGLASS,
                        "&#78F5CC&lʀᴇѕɪᴢᴇ",
                        "&7Replace bounds with your selection."),
                () -> refresh(p, id, "resize", ""));
        int seconds =
                List.of(60, 300, 600, 900, 1800, 3600).stream()
                        .filter(n -> n > a.interval())
                        .findFirst()
                        .orElse(60);
        m.button(
                23,
                icon(
                        Material.CLOCK,
                        "&#BFAAFF&l" + Ui.time(a.interval()),
                        "&7Click to change to &f" + Ui.time(seconds),
                        "&7Custom: /afkdx interval " + id + " <seconds>"),
                () -> refresh(p, id, "interval", "" + seconds));
        m.button(36, icon(Material.ARROW, "&fAll areas"), () -> home(p, 0));
        m.button(
                40,
                icon(Material.ENDER_PEARL, "&#78F5CC&lᴠɪѕɪᴛ", "&7Test /afk " + id),
                () -> {
                    p.closeInventory();
                    plugin.engine.start(p, id);
                });
        m.button(
                44,
                icon(Material.BARRIER, "&#FF8F99&lʀᴇᴍᴏᴠᴇ", "&7Requires confirmation."),
                () -> {
                    var confirm = new Menu(cfg, "ʀᴇᴍᴏᴠᴇ?", 3);
                    confirm.button(
                            11, icon(Material.LIME_CONCRETE, "&aKeep " + id), () -> detail(p, a));
                    confirm.button(
                            15,
                            icon(Material.RED_CONCRETE, "&cDelete " + id),
                            () -> {
                                execute(p, "remove", id, "confirm");
                                home(p, 0);
                            });
                    p.openInventory(confirm.inv);
                });
        p.openInventory(m.inv);
    }

    private void refresh(Player p, String id, String action, String value) {
        execute(p, action, id, value);
        Area current = plugin.settings.areas().get(id);
        if (current == null) home(p, 0);
        else detail(p, current);
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || !e.isLeftClick() || e.isShiftClick())
            return;
        Runnable action = m.actions.get(e.getRawSlot());
        if (action == null) return;
        plugin.platform.next(
                p,
                () -> {
                    if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != m)
                        return;
                    if (!p.hasPermission("afkdx.admin")) {
                        p.closeInventory();
                        return;
                    }
                    if (m.snapshot != plugin.settings) {
                        home(p, 0);
                        return;
                    }
                    ui.sound(p, "ui.button.click", 1.25f);
                    action.run();
                });
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    void close() {
        if (!plugin.platform.regionized())
            for (Player p : Bukkit.getOnlinePlayers())
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu)
                    p.closeInventory();
        selections.clear();
    }
}
