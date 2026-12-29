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
    void invalidNamesCannotBecomeYamlPathsOrCommands() {
        for (String id : List.of("a.b", "list", "cancel", "bad id", "U", "")) {
            assertThrows(IllegalArgumentException.class, () -> ConfigStore.areaId(id));
        }
    }
}
