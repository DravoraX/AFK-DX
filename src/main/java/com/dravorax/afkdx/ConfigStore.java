package com.dravorax.afkdx;

import static com.dravorax.afkdx.Settings.*;

import org.bukkit.Material;
import org.bukkit.boss.*;
import org.bukkit.configuration.*;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

final class ConfigStore {
    static final String AREAS = "modules/areas.yml";
    static final List<String> FILES =
            List.of(
                    "config.yml",
                    "messages.yml",
                    AREAS,
                    "modules/rewards.yml",
                    "modules/teleport.yml",
                    "modules/display.yml");
    final Path root;
    private String areaSource;

    ConfigStore(Path root) {
        this.root = root;
    }

    Settings load() throws Exception {
        String raw = Files.readString(root.resolve(AREAS));
        Settings next = parse(yaml(AREAS, raw));
        areaSource = raw;
        return next;
    }

    // Refuse to overwrite edits made in a text editor. Validate before replacing the file.
    Settings edit(Consumer<YamlConfiguration> change) throws Exception {
        Path path = root.resolve(AREAS);
        if (!Files.readString(path).equals(areaSource))
            throw new IllegalArgumentException("Areas changed on disk. Run /afkdx reload first.");
        var doc = yaml(AREAS, areaSource);
        change.accept(doc);
        String raw = doc.saveToString();
        Settings next = parse(yaml(AREAS, raw));
        Path temp = Files.createTempFile(path.getParent(), "areas-", ".tmp");
        try {
            Files.writeString(temp, raw, StandardCharsets.UTF_8);
            try {
                Files.move(
                        temp,
                        path,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        areaSource = raw;
        return next;
    }

    private YamlConfiguration read(String file) throws Exception {
        return yaml(file, Files.readString(root.resolve(file)));
    }

    private YamlConfiguration yaml(String file, String text) throws Exception {
        var doc = new YamlConfiguration();
        try {
            doc.loadFromString(text);
        } catch (InvalidConfigurationException e) {
            throw bad(file + " — " + e.getMessage());
        }
        return doc;
    }

    private Settings parse(YamlConfiguration regions) throws Exception {
        var core = read("config.yml");
        number(core, "schema-version", 1, 1);
        int interval = number(core, "reward-interval-seconds", 1, 604800);
        var t = read("modules/teleport.yml");
        double tolerance = t.getDouble("movement-tolerance", Double.NaN);
        if (!(tolerance >= 0 && tolerance <= 10)) throw bad("movement-tolerance must be 0 to 10");
        Travel travel =
                new Travel(
                        flag(t, "enabled"),
                        number(t, "countdown-seconds", 0, 300),
                        flag(t, "cancel-on-movement"),
                        flag(t, "cancel-on-damage"),
                        tolerance,
                        flag(t, "safety-checks"));
        var d = read("modules/display.yml");
        Set<Integer> reminders = new HashSet<>();
        for (Object v : list(d, "chat-at-seconds")) {
            if (!(v instanceof Integer n) || n < 1)
                throw bad("chat-at-seconds needs positive whole seconds");
            reminders.add(n);
        }
        Display display =
                new Display(
                        flag(d, "boss-bar"),
                        BarColor.valueOf(str(d, "reward-color")),
                        BarColor.valueOf(str(d, "travel-color")),
                        BarStyle.valueOf(str(d, "style")),
                        flag(d, "teleport-titles"),
                        flag(d, "sounds"),
                        Set.copyOf(reminders),
                        flag(d, "announce-entry"));
        Map<String, String> messages = new HashMap<>();
        var msg = read("messages.yml");
        try (var stream = getClass().getResourceAsStream("/messages.yml")) {
            var defaults =
                    yaml(
                            "messages.yml",
                            new String(
                                    Objects.requireNonNull(stream).readAllBytes(),
                                    StandardCharsets.UTF_8));
            for (String key : defaults.getKeys(false)) messages.put(key, str(msg, key));
        }
        var profiles = profiles(section(read("modules/rewards.yml"), "profiles"));
        Map<String, Area> areas = new TreeMap<>();
        Map<String, List<Area>> worlds = new HashMap<>();
        var nodes = section(regions, "areas");
        for (String id : nodes.getKeys(false)) {
            areaId(id);
            var c = section(nodes, id);
            String w = str(c, "world");
            Box box = Box.between(point(w, c, "min"), point(w, c, "max"));
            Profile profile = profiles.get(str(c, "profile"));
            if (profile == null || w.isBlank()) throw bad(id + " needs a world and valid profile");
            Spawn spawn = null;
            if (c.contains("spawn")) {
                var s = coords(c, "spawn", 5);
                spawn = new Spawn(s[0], s[1], s[2], (float) s[3], (float) s[4]);
                if (!box.contains(
                                (int) Math.floor(s[0]),
                                (int) Math.floor(s[1]),
                                (int) Math.floor(s[2]))
                        || Math.abs(s[4]) > 90) throw bad("Invalid spawn or outside area " + id);
            }
            int seconds =
                    c.contains("interval-seconds") ? number(c, "interval-seconds", 0, 604800) : 0;
            Area a =
                    new Area(
                            id,
                            c.getString("name", id),
                            box,
                            profile,
                            priority(c),
                            permission(c),
                            seconds == 0 ? interval : seconds,
                            spawn);
            areas.put(id, a);
            worlds.computeIfAbsent(w, k -> new ArrayList<>()).add(a);
        }
        worlds.replaceAll(
                (k, v) ->
                        v.stream()
                                .sorted(
                                        Comparator.comparingInt(Area::priority)
                                                .reversed()
                                                .thenComparing(Area::id))
                                .toList());
        String def = str(regions, "default-area");
        if (!def.isEmpty() && !areas.containsKey(def)) throw bad("Unknown default-area: " + def);
        Settings result =
                new Settings(
                        flag(core, "startup.console-banner"),
                        flag(core, "allow-spectators"),
                        flag(core, "log-rewards"),
                        interval,
                        travel,
                        display,
                        Map.copyOf(messages),
                        profiles,
                        Collections.unmodifiableMap(areas),
                        Map.copyOf(worlds),
                        def);
        for (Area a : areas.values()) {
            Spawn s = a.spawn();
            if (s != null
                    && result.at(
                                    a.box().min().world(),
                                    (int) Math.floor(s.x()),
                                    (int) Math.floor(s.y()),
                                    (int) Math.floor(s.z()))
                            != a) throw bad("Another area takes priority at " + a.id() + " spawn");
        }
        return result;
    }

    private Map<String, Profile> profiles(ConfigurationSection nodes) {
        Map<String, Profile> profiles = new TreeMap<>();
        for (String id : nodes.getKeys(false)) {
            checkId(id);
            var p = section(nodes, id);
            var tiers = section(p, "tiers");
            var options = new ArrayList<Tier>();
            Set<Integer> priorities = new HashSet<>();
            for (String key : tiers.getKeys(false)) {
                checkId(key);
                var c = section(tiers, key);
                int priority = priority(c);
                if (!priorities.add(priority)) throw bad(id + " has duplicate tier priorities");
                Map<Material, Integer> items = new LinkedHashMap<>();
                if (c.contains("items")) {
                    var rewards = section(c, "items");
                    int slots = 0;
                    for (String name : rewards.getKeys(false)) {
                        Material m = Material.getMaterial(name);
                        if (m == null || m.isLegacy() || !m.isItem() || m.isAir())
                            throw bad("Invalid item " + name + " in " + id);
                        items.put(m, number(rewards, name, 1, 2304));
                        slots += Math.ceilDiv(items.get(m), m.getMaxStackSize());
                    }
                    if (slots > 36)
                        throw bad("Reward exceeds 36 inventory slots in " + id + "." + key);
                }
                List<String> commands = new ArrayList<>();
                if (c.contains("commands"))
                    for (Object raw : list(c, "commands")) {
                        if (!(raw instanceof String line)
                                || line.isBlank()
                                || line.strip().startsWith("/")
                                || line.contains("\n")
                                || line.contains("\r"))
                            throw bad("Invalid console command in " + id + "." + key);
                        commands.add(line.strip());
                    }
                if (items.isEmpty() && commands.isEmpty())
                    throw bad("Empty reward in " + id + "." + key);
                options.add(
                        new Tier(
                                key,
                                permission(c),
                                priority,
                                Collections.unmodifiableMap(items),
                                List.copyOf(commands),
                                c.getString("summary", "")));
            }
            options.sort(Comparator.comparingInt(Tier::priority).reversed());
            if (options.stream().filter(o -> o.permission().isEmpty()).count() != 1
                    || !options.getLast().permission().isEmpty())
                throw bad(id + " must have one fallback tier with the lowest priority");
            profiles.put(id, new Profile(id, p.getString("name", id), List.copyOf(options)));
        }
        if (profiles.isEmpty()) throw bad("Define at least one reward profile");
        return Collections.unmodifiableMap(profiles);
    }

    static void areaId(String id) {
        checkId(id);
        if (Set.of("status", "list", "cancel", "help").contains(id))
            throw bad("Reserved area ID: " + id);
    }

    private static void checkId(String id) {
        if (!id.matches("[a-z0-9_-]{1,32}"))
            throw bad("Use 1–32 lowercase letters, numbers, _ or - for IDs: " + id);
    }

    private static String permission(ConfigurationSection c) {
        return c.contains("permission") ? str(c, "permission").strip() : "";
    }

    private static int priority(ConfigurationSection c) {
        return c.contains("priority") ? number(c, "priority", -1000000, 1000000) : 0;
    }

    private static Point point(String w, ConfigurationSection c, String key) {
        var v = coords(c, key, 3);
        for (double x : v) if (Math.floor(x) != x) throw bad(key + " must be block coordinates");
        return new Point(w, (int) v[0], (int) v[1], (int) v[2]);
    }

    private static double[] coords(ConfigurationSection c, String key, int size) {
        var list = list(c, key);
        if (list.size() != size)
            throw bad(c.getCurrentPath() + "." + key + " needs " + size + " numbers");
        double[] out = new double[size];
        for (int i = 0; i < size; i++) {
            if (!(list.get(i) instanceof Number n) || !(Math.abs(n.doubleValue()) <= 30000000))
                throw bad("Invalid coordinate: " + key);
            out[i] = n.doubleValue();
        }
        return out;
    }

    private static ConfigurationSection section(ConfigurationSection c, String key) {
        if (!c.isConfigurationSection(key))
            throw bad("Missing section " + key + " in " + c.getCurrentPath());
        return c.getConfigurationSection(key);
    }

    private static List<?> list(ConfigurationSection c, String key) {
        if (!c.isList(key)) throw bad("Expected a list at " + key);
        return c.getList(key);
    }

    private static boolean flag(ConfigurationSection c, String key) {
        if (!c.isBoolean(key)) throw bad("Expected true/false at " + key);
        return c.getBoolean(key);
    }

    private static String str(ConfigurationSection c, String key) {
        if (!c.isString(key)) throw bad("Expected text at " + c.getCurrentPath() + "." + key);
        return c.getString(key);
    }

    private static int number(ConfigurationSection c, String key, int min, int max) {
        if (!c.isInt(key) || c.getInt(key) < min || c.getInt(key) > max)
            throw bad(
                    c.getCurrentPath()
                            + "."
                            + key
                            + " must be a whole number from "
                            + min
                            + " to "
                            + max);
        return c.getInt(key);
    }

    private static IllegalArgumentException bad(String text) {
        return new IllegalArgumentException(text);
    }
}
