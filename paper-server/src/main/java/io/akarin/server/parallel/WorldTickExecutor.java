package io.akarin.server.parallel;

import ca.spottedleaf.moonrise.common.util.WorldUtil;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RunnableFuture;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

public final class WorldTickExecutor {
    private final ServerLevel world;
    private final LinkedBlockingQueue<RunnableFuture<?>> mailbox = new LinkedBlockingQueue<>();
    private final AtomicLong submittedTasks = new AtomicLong();
    private volatile boolean running = true;
    private volatile Thread ownerThread;
    private volatile String currentTaskName = "idle";
    private volatile long currentTaskStartedAt = -1L;

    WorldTickExecutor(final ServerLevel world, final String threadName) {
        this.world = world;
        this.ownerThread = new Thread(() -> this.runLoop(), threadName);
    }

    ServerLevel getWorld() {
        return this.world;
    }

    Thread getOwnerThread() {
        return this.ownerThread;
    }

    String getCurrentTaskName() {
        return this.currentTaskName;
    }

    long getCurrentTaskStartedAt() {
        return this.currentTaskStartedAt;
    }

    int getQueuedTasks() {
        return this.mailbox.size();
    }

    void start() {
        this.ownerThread.start();
    }

    boolean isWorldThread() {
        return Thread.currentThread() == this.ownerThread;
    }

    void ensureWorldThread() {
        if (!this.isWorldThread()) {
            throw new IllegalStateException(
                "World access for " + WorldUtil.getWorldName(this.world) + " from " + Thread.currentThread().getName() + ", expected " + this.ownerThread.getName()
            );
        }
    }

    FutureTask<Void> submit(final Runnable task) {
        final FutureTask<Void> future = new FutureTask<>(task, null);
        this.enqueue(future);
        return future;
    }

    <T> FutureTask<T> submit(final Callable<T> task) {
        final FutureTask<T> future = new FutureTask<>(task);
        this.enqueue(future);
        return future;
    }

    <T> T callSync(final Callable<T> task) {
        if (this.isWorldThread()) {
            try {
                return task.call();
            } catch (final Exception ex) {
                throw new RuntimeException(ex);
            }
        }

        final FutureTask<T> future = this.submit(task);
        try {
            return future.get();
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted waiting for world task " + this.ownerThread.getName(), ex);
        } catch (final ExecutionException ex) {
            final Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new RuntimeException("Exception running world task on " + this.ownerThread.getName(), cause);
        }
    }

    void shutdown() {
        this.running = false;
        this.ownerThread.interrupt();
    }

    void awaitShutdown(final long joinMillis) throws InterruptedException {
        this.ownerThread.join(joinMillis);
    }

    private void enqueue(final RunnableFuture<?> future) {
        if (!this.running) {
            throw new RejectedExecutionException("Rejected task for " + this.ownerThread.getName() + " because executor is shutting down");
        }

        this.submittedTasks.incrementAndGet();
        this.mailbox.offer(future);
    }

    private void runLoop() {
        WorldThreadingManager.setCurrentExecutor(this);
        if (ParallelWorldConfig.DEBUG_LOG) {
            MinecraftServer.LOGGER.info("Started world thread {} for {}", this.ownerThread.getName(), WorldUtil.getWorldName(this.world));
        }

        try {
            while (this.running || !this.mailbox.isEmpty()) {
                final RunnableFuture<?> task;
                try {
                    task = this.mailbox.take();
                } catch (final InterruptedException ex) {
                    if (!this.running) {
                        break;
                    }
                    continue;
                }

                this.runTask(task);
            }
        } finally {
            WorldThreadingManager.clearCurrentExecutor(this);
            if (ParallelWorldConfig.DEBUG_LOG) {
                MinecraftServer.LOGGER.info("Stopped world thread {} for {}", this.ownerThread.getName(), WorldUtil.getWorldName(this.world));
            }
        }
    }

    private void runTask(final RunnableFuture<?> task) {
        this.currentTaskStartedAt = System.currentTimeMillis();
        this.currentTaskName = "task-" + this.submittedTasks.get();
        try {
            task.run();
        } finally {
            this.currentTaskName = "idle";
            this.currentTaskStartedAt = -1L;
        }
    }
}
