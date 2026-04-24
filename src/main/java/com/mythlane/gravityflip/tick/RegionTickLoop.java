package com.mythlane.gravityflip.tick;

import com.hypixel.hytale.server.core.universe.world.World;
import com.mythlane.gravityflip.physics.GravityApplier;
import com.mythlane.gravityflip.region.RegionRegistry;
import com.mythlane.gravityflip.viz.RegionVisualizer;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dedicated single-thread daemon scheduler that polls for entity-in-region detection at 100ms
 * and drives gravity application + visualization.
 */
public final class RegionTickLoop {

    private static final long INITIAL_DELAY_MS = 2_000L;
    private static final long PERIOD_MS = 100L;

    private final ScheduledExecutorService scheduler;
    private volatile ScheduledFuture<?> future;
    private final Consumer<Throwable> errorHandler;
    private final RegionRegistry registry;
    private final GravityApplier gravityApplier;
    private final RegionVisualizer regionVisualizer;

    public RegionTickLoop(RegionRegistry registry, Consumer<Throwable> errorHandler) {
        this(registry, null, null, errorHandler);
    }

    public RegionTickLoop(RegionRegistry registry, GravityApplier gravityApplier, Consumer<Throwable> errorHandler) {
        this(registry, gravityApplier, null, errorHandler);
    }

    public RegionTickLoop(RegionRegistry registry, GravityApplier gravityApplier,
                          RegionVisualizer regionVisualizer, Consumer<Throwable> errorHandler) {
        this.registry = registry;
        this.gravityApplier = gravityApplier;
        this.regionVisualizer = regionVisualizer;
        this.errorHandler = errorHandler == null ? t -> {} : errorHandler;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "GravityFlip-Detect");
            t.setDaemon(true);
            return t;
        });
    }

    /** Starts with the canonical 2s initial delay, polling at 100ms. */
    public void start(World world) {
        startWithDelay(INITIAL_DELAY_MS, world);
    }

    /** Starts with a custom initial delay (used by tests + the plugin's lazy-world-supplier path). */
    public void startWithDelay(long initialDelayMs, World world) {
        startWithDelay(initialDelayMs, () -> world);
    }

    /** Starts with a custom initial delay and a supplier that resolves the World lazily each tick. */
    public void startWithDelay(long initialDelayMs, Supplier<World> worldSupplier) {
        Runnable tick = () -> {
            World w = worldSupplier.get();
            if (w == null) return;
            registry.refreshFor(w);
            if (gravityApplier != null || regionVisualizer != null) {
                var snapshot = registry.currentSnapshot(w);
                if (gravityApplier != null) gravityApplier.apply(w, snapshot);
                if (regionVisualizer != null) regionVisualizer.visualize(w, snapshot);
            }
        };
        scheduleGuarded(initialDelayMs, tick);
    }

    /** Test-friendly overload: schedules an arbitrary runnable. */
    public void startWithDelay(long initialDelayMs, Runnable tick) {
        scheduleGuarded(initialDelayMs, tick);
    }

    private void scheduleGuarded(long initialDelayMs, Runnable tick) {
        Runnable guarded = () -> {
            try { tick.run(); }
            catch (Throwable th) { errorHandler.accept(th); }
        };
        this.future = scheduler.scheduleAtFixedRate(
                guarded, initialDelayMs, PERIOD_MS, TimeUnit.MILLISECONDS);
    }

    /** Stops the scheduler with the shutdown -> awaitTermination(5s) -> shutdownNow idiom. */
    public void stop() {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) scheduler.shutdownNow();
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public ScheduledFuture<?> future() { return future; }
}
