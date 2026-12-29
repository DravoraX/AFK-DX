package com.dravorax.afkdx;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Keeps the single JAR loadable on servers without Paper's scheduler classes. */
class Platform {
    final Plugin plugin;

    Platform(Plugin plugin) {
        this.plugin = plugin;
    }

    static Platform detect(Plugin plugin) {
        try {
            Class.forName(
                    "io.papermc.paper.threadedregions.RegionizedServer",
                    false,
                    Bukkit.getServer().getClass().getClassLoader());
        } catch (ClassNotFoundException standardServer) {
            return new Platform(plugin);
        }
        try {
            return new Folia(plugin);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "Folia detected but required scheduler APIs are missing", e);
        }
    }

    boolean regionized() {
        return false;
    }

    void start(Engine engine) {
        Bukkit.getScheduler().runTaskTimer(plugin, engine, 1L, 5L);
    }

    void joined(Player player, Engine engine) {}

    void next(Player player, Runnable action) {
        Bukkit.getScheduler().runTask(plugin, action);
    }

    void global(Runnable action) {
        action.run();
    }

    void reply(Player player, Runnable action) {
        action.run();
    }

    boolean owns(Location where) {
        return true;
    }

    void check(Player player, Location dest, BooleanSupplier test, Consumer<Boolean> result) {
        result.accept(test.getAsBoolean());
    }

    void teleport(Player player, Location dest, Consumer<Boolean> result) {
        result.accept(player.teleport(dest, TeleportCause.PLUGIN));
    }

    /** Resolve public API methods once. No server internals or blocking future waits. */
    private static final class Folia extends Platform {
        private final Method scheduler,
                execute,
                repeat,
                dispatch,
                at,
                asyncTeleport,
                owned,
                loadChunk;
        private final Object global, regions;

        Folia(Plugin plugin) throws ReflectiveOperationException {
            super(plugin);
            scheduler = Entity.class.getMethod("getScheduler");
            execute =
                    scheduler
                            .getReturnType()
                            .getMethod(
                                    "execute",
                                    Plugin.class,
                                    Runnable.class,
                                    Runnable.class,
                                    long.class);
            repeat =
                    scheduler
                            .getReturnType()
                            .getMethod(
                                    "runAtFixedRate",
                                    Plugin.class,
                                    Consumer.class,
                                    Runnable.class,
                                    long.class,
                                    long.class);
            Method globalGetter = Bukkit.class.getMethod("getGlobalRegionScheduler");
            global = globalGetter.invoke(null);
            dispatch =
                    globalGetter.getReturnType().getMethod("execute", Plugin.class, Runnable.class);
            Method regionGetter = Bukkit.class.getMethod("getRegionScheduler");
            regions = regionGetter.invoke(null);
            at =
                    regionGetter
                            .getReturnType()
                            .getMethod("execute", Plugin.class, Location.class, Runnable.class);
            owned = Bukkit.class.getMethod("isOwnedByCurrentRegion", Location.class, int.class);
            asyncTeleport =
                    Entity.class.getMethod("teleportAsync", Location.class, TeleportCause.class);
            loadChunk = World.class.getMethod("getChunkAtAsync", Location.class, boolean.class);
        }

        private static Object call(Method method, Object target, Object... args) {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof RuntimeException cause) throw cause;
                throw new IllegalStateException(method.getName(), e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(method.getName(), e);
            }
        }

        @Override
        boolean regionized() {
            return true;
        }

        @Override
        void start(Engine engine) {
            for (Player player : Bukkit.getOnlinePlayers()) joined(player, engine);
        }

        @Override
        void joined(Player player, Engine engine) {
            // EntityScheduler retires this task on disconnect and follows region/world transfers.
            Consumer<Object> ticker =
                    new Consumer<>() {
                        private int phase;

                        @Override
                        public void accept(Object ignored) {
                            engine.tick(player, (phase++ & 3) == 0);
                        }
                    };
            call(repeat, call(scheduler, player), plugin, ticker, null, 1L, 5L);
        }

        @Override
        void next(Player player, Runnable action) {
            if (plugin.isEnabled())
                call(execute, call(scheduler, player), plugin, action, null, 1L);
        }

        @Override
        void reply(Player player, Runnable action) {
            next(player, action);
        }

        @Override
        void global(Runnable action) {
            call(dispatch, global, plugin, action);
        }

        @Override
        boolean owns(Location where) {
            // The collision check can cross a chunk boundary.
            return (boolean) call(owned, null, where, 1);
        }

        @Override
        void check(Player player, Location dest, BooleanSupplier test, Consumer<Boolean> result) {
            CompletableFuture<?> loaded =
                    (CompletableFuture<?>) call(loadChunk, dest.getWorld(), dest, true);
            loaded.whenComplete(
                    (chunk, error) -> {
                        if (!plugin.isEnabled()) return;
                        if (error != null || chunk == null) {
                            complete(player, result, false, error);
                            return;
                        }
                        try {
                            Runnable inspect =
                                    () -> {
                                        boolean safe;
                                        try {
                                            safe = test.getAsBoolean();
                                        } catch (RuntimeException ex) {
                                            complete(player, result, false, ex);
                                            return;
                                        }
                                        complete(player, result, safe, null);
                                    };
                            call(at, regions, plugin, dest, inspect);
                        } catch (RuntimeException ex) {
                            complete(player, result, false, ex);
                        }
                    });
        }

        @Override
        void teleport(Player player, Location dest, Consumer<Boolean> result) {
            CompletableFuture<?> moved =
                    (CompletableFuture<?>) call(asyncTeleport, player, dest, TeleportCause.PLUGIN);
            moved.whenComplete(
                    (success, error) ->
                            complete(player, result, Boolean.TRUE.equals(success), error));
        }

        private void complete(
                Player player, Consumer<Boolean> result, boolean ok, Throwable error) {
            if (error != null) plugin.getLogger().log(Level.WARNING, "AFK travel failed", error);
            next(player, () -> result.accept(ok && error == null));
        }
    }
}
