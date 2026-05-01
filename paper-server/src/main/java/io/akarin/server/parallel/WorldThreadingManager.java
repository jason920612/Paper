package io.akarin.server.parallel;

import ca.spottedleaf.moonrise.common.util.WorldUtil;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

public final class WorldThreadingManager {
    private static final Map<ServerLevel, WorldTickExecutor> EXECUTORS = new ConcurrentHashMap<>();
    private static final ThreadLocal<WorldTickExecutor> CURRENT = new ThreadLocal<>();

    private WorldThreadingManager() {
    }

    public static boolean enabled() {
        return ParallelWorldConfig.ENABLED;
    }

    public static long taskTimeoutMillis() {
        return ParallelWorldConfig.TASK_TIMEOUT_MILLIS;
    }

    public static void bindWorld(final ServerLevel world) {
        if (!enabled()) {
            return;
        }
        EXECUTORS.computeIfAbsent(world, key -> {
            final WorldTickExecutor executor = new WorldTickExecutor(key, createThreadName(key));
            executor.start();
            return executor;
        });
    }

    public static void bindWorlds(final Iterable<ServerLevel> worlds) {
        if (!enabled()) {
            return;
        }
        for (final ServerLevel world : worlds) {
            bindWorld(world);
        }
    }

    public static void unbindWorld(final ServerLevel world) {
        if (!enabled()) {
            return;
        }
        final WorldTickExecutor executor = EXECUTORS.remove(world);
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            executor.awaitShutdown(5_000L);
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
            MinecraftServer.LOGGER.warn("Interrupted while waiting for {} to stop", executor.getOwnerThread().getName(), ex);
        }
    }

    public static void shutdownAll() {
        if (!enabled()) {
            return;
        }
        for (final WorldTickExecutor executor : EXECUTORS.values()) {
            executor.shutdown();
        }
        for (final WorldTickExecutor executor : EXECUTORS.values()) {
            try {
                executor.awaitShutdown(5_000L);
            } catch (final InterruptedException ex) {
                Thread.currentThread().interrupt();
                MinecraftServer.LOGGER.warn("Interrupted while waiting for {} to stop", executor.getOwnerThread().getName(), ex);
                return;
            }
        }
        EXECUTORS.clear();
    }

    public static boolean isWorldThread(final ServerLevel world) {
        if (!enabled()) {
            return false;
        }
        final WorldTickExecutor executor = EXECUTORS.get(world);
        return executor != null && executor.isWorldThread();
    }

    public static void ensureWorldThread(final ServerLevel world) {
        if (!enabled()) {
            return;
        }
        getExecutor(world).ensureWorldThread();
    }

    public static FutureTask<Void> execute(final ServerLevel world, final Runnable task) {
        if (!enabled()) {
            final FutureTask<Void> future = new FutureTask<>(task, null);
            future.run();
            return future;
        }
        return getExecutor(world).submit(task);
    }

    public static <T> T callSync(final ServerLevel world, final Callable<T> task) {
        if (!enabled()) {
            try {
                return task.call();
            } catch (final Exception ex) {
                throw new RuntimeException(ex);
            }
        }
        return getExecutor(world).callSync(task);
    }

    public static Collection<WorldTickExecutor> executors() {
        return new ArrayList<>(EXECUTORS.values());
    }

    public static List<ThreadInfo> dumpThreadInfos() {
        final List<ThreadInfo> infos = new ArrayList<>();
        for (final WorldTickExecutor executor : EXECUTORS.values()) {
            final Thread thread = executor.getOwnerThread();
            final ThreadInfo info = ManagementFactory.getThreadMXBean().getThreadInfo(thread.getId(), Integer.MAX_VALUE);
            if (info != null) {
                infos.add(info);
            }
        }
        return infos;
    }

    public static String describeExecutor(final WorldTickExecutor executor) {
        final long startedAt = executor.getCurrentTaskStartedAt();
        final long runningFor = startedAt == -1L ? 0L : Math.max(0L, System.currentTimeMillis() - startedAt);
        return executor.getOwnerThread().getName() + " world=" + WorldUtil.getWorldName(executor.getWorld())
            + " task=" + executor.getCurrentTaskName()
            + " queued=" + executor.getQueuedTasks()
            + " runningForMs=" + runningFor;
    }

    static void setCurrentExecutor(final WorldTickExecutor executor) {
        CURRENT.set(executor);
    }

    static void clearCurrentExecutor(final WorldTickExecutor executor) {
        final WorldTickExecutor current = CURRENT.get();
        if (current == executor) {
            CURRENT.remove();
        }
    }

    private static WorldTickExecutor getExecutor(final ServerLevel world) {
        final WorldTickExecutor executor = EXECUTORS.get(world);
        if (executor == null) {
            throw new IllegalStateException("No world executor bound for " + WorldUtil.getWorldName(world));
        }
        return executor;
    }

    private static String createThreadName(final ServerLevel world) {
        final String path = world.dimension().identifier().getPath();
        return switch (path) {
            case "overworld" -> "WorldThread-overworld";
            case "the_nether" -> "WorldThread-the_nether";
            case "the_end" -> "WorldThread-the_end";
            default -> "WorldThread-" + path.replace('/', '_');
        };
    }
}
