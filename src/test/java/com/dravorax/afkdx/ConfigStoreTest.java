package com.dravorax.afkdx;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;

class ConfigStoreTest {
    @TempDir Path root;
    ConfigStore store;
    Path regions;
    Path rewards;

    @BeforeEach
    void fixture() throws Exception {
        store = new ConfigStore(root);
        Files.createDirectories(root.resolve("modules"));
        for (String file : ConfigStore.FILES) {
            try (var input = getClass().getResourceAsStream("/" + file)) {
                Files.copy(Objects.requireNonNull(input), root.resolve(file));
            }
        }
        regions = root.resolve(ConfigStore.AREAS);
        rewards = root.resolve("modules/rewards.yml");
        // Material registries belong to a running server. Exercise the command-only config here.
        Files.writeString(
                rewards,
                """
                profiles:
                  main:
                    tiers:
                      free: {permission: "", priority: 0, commands: ["say hello"]}
                      pro: {permission: "rank.pro", priority: 1, commands: ["say pro"]}
                """);
    }

    @Test
    void firstRun() throws Exception {
        var cfg = store.load();
        assertEquals(300, cfg.interval());
        assertEquals(5, cfg.travel().delay());
        assertTrue(cfg.display().bar());
        assertTrue(cfg.areas().isEmpty());
        assertEquals("pro", cfg.profiles().get("main").select(x -> true).id());
    }

    private void areas() throws Exception {
        Files.writeString(
                regions,
                """
                default-area: lake
                areas:
                  lake:
                    world: world
                    min: [10, 7, 10]
                    max: [-10, 4, -10]
                    profile: main
                    spawn: [-1.5, 5.0, 1.5, 0, 0]
                  island:
                    world: world
                    min: [0, 5, 0]
                    max: [5, 5, 5]
                    profile: main
                    priority: 4
                    permission: private.island
                    interval-seconds: 3600
                """);
    }

    @Test
    void overlappingZonesAreExclusive() throws Exception {
        areas();
        var cfg = store.load();
        var island = cfg.at("world", 2, 5, 1);
        assertEquals("island", island.id());
        assertFalse(island.allows(n -> false));
        assertEquals(3600, island.interval());
        assertEquals(300, cfg.at("world", -2, 5, 1).interval());
        assertNull(cfg.at("world_nether", 2, 5, 1));
    }

    @Test
    void spawnCannotBeShadowed() throws Exception {
        areas();
        store.load();
        assertThrows(
                IllegalArgumentException.class,
                () -> store.edit(doc -> doc.set("areas.lake.spawn", List.of(0, 5, 0, 0, 0))));
    }

    @Test
    void invalidEditLeavesFileIntact() throws Exception {
        areas();
        store.load();
        String before = Files.readString(regions);
        assertThrows(
                IllegalArgumentException.class,
                () -> store.edit(doc -> doc.set("areas.lake.profile", "missing")));
        assertThrows(
                IllegalArgumentException.class,
                () -> store.edit(doc -> doc.set("areas.lake.interval-seconds", -2)));
        assertEquals(before, Files.readString(regions));
        store.edit(doc -> doc.set("areas.lake.interval-seconds", 80));
        assertEquals(80, store.load().areas().get("lake").interval());
    }

    @Test
    void externalChangesAreProtected() throws Exception {
        store.load();
        Files.writeString(regions, "# manually edited\n", StandardOpenOption.APPEND);
        assertThrows(
                IllegalArgumentException.class,
                () -> store.edit(doc -> doc.set("default-area", "")));
        assertTrue(Files.readString(regions).contains("manually edited"));
    }

    @Test
    void rejectsDuplicatePrioritiesAndMissingFallback() throws Exception {
        String before = Files.readString(rewards);
        Files.writeString(rewards, before.replace("priority: 1", "priority: 0"));
        assertThrows(IllegalArgumentException.class, store::load);
        Files.writeString(rewards, before.replace("\"\"", "\"rank.free\""));
        assertThrows(IllegalArgumentException.class, store::load);
    }

    @Test
    void simpleRewardsWorkAlongsideRankedProfiles() throws Exception {
        areas();
        Files.writeString(
                root.resolve("config.yml"),
                """

                rewards:
                  payday:
                    summary: "100 coins + 5 points"
                    commands:
                      - "/eco give {player} 100"
                      - "points give {player} 5"
                """,
                StandardOpenOption.APPEND);
        store.load();
        var settings = store.edit(doc -> doc.set("areas.lake.profile", "payday"));
        assertTrue(settings.profiles().containsKey("main"));
        var a = settings.areas().get("lake");
        var tier = a.profile().select(n -> false);
        assertEquals("100 coins + 5 points", tier.summary());
        assertEquals(
                List.of("eco give Alex 100", "points give Alex 5"),
                tier.commands().stream()
                        .map(cmd -> Rewards.expand(cmd, "Alex", "uuid", a, tier))
                        .toList());
    }

    @Test
    void displayEditsPreserveProgressAndStableCommandIds() throws Exception {
        areas();
        Files.writeString(
                regions,
                Files.readString(regions).replace("lake:\n", "lake:\n    name: Old Name\n"));
        var original = store.load().areas().get("lake");
        assertEquals("Old Name", original.name());
        Files.writeString(
                rewards,
                Files.readString(rewards)
                        .replace(
                                "priority: 1",
                                "priority: 1, display-name: \"Gold Club\", summary: \"5 points\""));
        var cfg =
                store.edit(
                        doc -> {
                            doc.set("areas.lake.display-name", "&#78F5CCCloud Garden");
                            doc.set("areas.lake.display.reward-color", "purple");
                            doc.set("areas.lake.display.style", "solid");
                            doc.set(
                                    "areas.lake.display.reward-bar",
                                    "{area} • {tier} • {reward} • {time} / {interval} • {id}");
                        });
        var a = cfg.areas().get("lake");
        var tier = a.profile().select(n -> true);
        assertTrue(original.sameRules(a));
        assertEquals("PURPLE", a.display().reward().name());
        assertEquals("SOLID", a.display().style().name());
        assertEquals(cfg.display().travel(), a.display().travel());
        assertEquals(
                cfg.messages().get("travel-bar"),
                a.display().template("travel-bar", cfg.messages()));
        String title =
                Ui.format(a.display().template("reward-bar", cfg.messages()), "Alex", a, tier, 63);
        assertEquals(
                "Cloud Garden • Gold Club • 5 points • 01:03 / 05:00 • lake",
                org.bukkit.ChatColor.stripColor(title));
        assertEquals(
                "pay Alex uuid lake pro",
                Rewards.expand("pay {player} {uuid} {area} {tier}", "Alex", "uuid", a, tier));
        assertFalse(
                a.sameRules(
                        store.edit(doc -> doc.set("areas.lake.interval-seconds", 60))
                                .areas()
                                .get("lake")));
        Files.writeString(rewards, Files.readString(rewards).replace("say pro", "say another"));
        assertFalse(a.sameRules(store.load().areas().get("lake")));
    }

    @Test
    void invalidBarOrInvisibleNameCannotOverwriteAreas() throws Exception {
        areas();
        store.load();
        String before = Files.readString(regions);
        for (String path :
                List.of("display.reward-color", "display.style", "display.typo", "display-name")) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> store.edit(doc -> doc.set("areas.lake." + path, "&b")));
            assertEquals(before, Files.readString(regions));
        }
    }

    @Test
    void duplicateAndAmbiguousProfilesFailClearly() throws Exception {
        var core = root.resolve("config.yml");
        String before = Files.readString(core);
        Files.writeString(core, before + "\nrewards:\n  main:\n    commands: say duplicate\n");
        assertTrue(
                assertThrows(IllegalArgumentException.class, store::load)
                        .getMessage()
                        .contains("Duplicate reward profile"));
        Files.writeString(core, before);
        Files.writeString(rewards, "profiles:\n  mixed:\n    commands: say hello\n    tiers: {}\n");
        assertTrue(
                assertThrows(IllegalArgumentException.class, store::load)
                        .getMessage()
                        .contains("into each tier"));
    }

    @Test
    void errorsIdentifyTheBadCommandAndDoNotDiscardTheRestSilently() throws Exception {
        Files.writeString(rewards, "profiles:\n  cash:\n    commands: [\"one\",\"/\"]\n");
        var error = assertThrows(IllegalArgumentException.class, store::load);
        assertTrue(error.getMessage().contains("profiles.cash.commands[2]"));
        Files.writeString(rewards, "profiles:\n  cash:\n    commands: /pay {player} 25\n");
        assertEquals(
                List.of("pay {player} 25"),
                store.load().profiles().get("cash").tiers().getFirst().commands());
    }

    @Test
    void invalidNamesCannotBecomeYamlPathsOrCommands() {
        for (String id : List.of("a.b", "list", "cancel", "bad id", "U", "")) {
            assertThrows(IllegalArgumentException.class, () -> ConfigStore.areaId(id));
        }
    }
}
