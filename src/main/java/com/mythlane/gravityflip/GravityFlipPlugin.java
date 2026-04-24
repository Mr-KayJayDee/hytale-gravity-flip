package com.mythlane.gravityflip;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.server.core.util.Config;
import com.mythlane.gravityflip.config.GravityFlipConfig;
import com.mythlane.gravityflip.physics.FallDamageGuard;
import com.mythlane.gravityflip.physics.FallDamageSuppressorSystem;
import com.mythlane.gravityflip.physics.GravityApplier;
import com.mythlane.gravityflip.region.GravityFlipRegion;
import com.mythlane.gravityflip.region.RegionRegistry;
import com.mythlane.gravityflip.tick.RegionTickLoop;
import com.mythlane.gravityflip.command.GravityFlipCommand;
import com.mythlane.gravityflip.viz.RegionVisualizer;
import com.mythlane.gravityflip.wand.GravityFlipWandInteraction;
import com.mythlane.gravityflip.wand.WandSelectionStore;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction;

import java.util.concurrent.ScheduledFuture;
import java.util.logging.Level;

/** Entry point for the Gravity Flip plugin (Hytale Server API setup/shutdown lifecycle). */
public class GravityFlipPlugin extends JavaPlugin {

    // Persisted region store at <dataDirectory>/regions.json. The named withConfig(name, codec)
    // overload is REQUIRED — the 1-arg overload hardcodes the filename to config.json.
    private final Config<GravityFlipConfig> configHolder =
            withConfig("regions", GravityFlipConfig.CODEC);

    private RegionRegistry registry;
    private RegionTickLoop tickLoop;
    private GravityApplier gravityApplier;
    private FallDamageGuard fallDamageGuard;
    private RegionVisualizer regionVisualizer;
    private WandSelectionStore wandSelectionStore;

    public GravityFlipPlugin(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        // Do NOT call configHolder.get() here — it blocks until preLoad() completes.
        // Safe call sites are start() and any later lifecycle phase.
        //
        // World acquisition: PrepareUniverseEvent only exposes a WorldConfigProvider, not a
        // Universe/World. We use a Supplier<World> that resolves Universe.get().getDefaultWorld()
        // lazily on each tick; until the universe is ready, the supplier returns null and the
        // tick is a no-op.
        this.fallDamageGuard = new FallDamageGuard();
        getEntityStoreRegistry().registerSystem(new FallDamageSuppressorSystem(
                fallDamageGuard,
                th -> getLogger().at(Level.WARNING).withCause(th).log("fallDamageSuppressor handle failed")));

        this.wandSelectionStore = new WandSelectionStore();
        GravityFlipWandInteraction.bindStore(this.wandSelectionStore);
        getCodecRegistry(Interaction.CODEC).register(
                "GravityFlipWand",
                GravityFlipWandInteraction.class,
                GravityFlipWandInteraction.CODEC);
    }

    @Override
    protected void start() {
        super.start();
        GravityFlipConfig cfg = configHolder.get();
        if (cfg.getRegions().isEmpty()) {
            cfg.getRegions().add(buildShowcaseRegion());
            configHolder.save();
            getLogger().at(Level.INFO).log(
                    "First-run: bootstrapped 1 showcase region in regions.json (edit or delete to customise)");
        }
        this.registry = new RegionRegistry(cfg, configHolder);
        this.gravityApplier = new GravityApplier(
                th -> getLogger().at(Level.WARNING).withCause(th).log("gravityApply failed"),
                fallDamageGuard);
        this.regionVisualizer = new RegionVisualizer(
                th -> getLogger().at(Level.WARNING).withCause(th).log("regionVisualize failed"));
        this.tickLoop = new RegionTickLoop(registry, gravityApplier, regionVisualizer, th ->
                getLogger().at(Level.WARNING).withCause(th).log("detectTick failed"));

        this.tickLoop.startWithDelay(2_000L, () -> {
            Universe u = Universe.get();
            return u == null ? null : u.getDefaultWorld();
        });

        // TaskRegistry.registerTask only accepts ScheduledFuture<Void>; the scheduler returns
        // ScheduledFuture<?>. Cast via raw types; the fallback keeps teardown deterministic
        // because shutdown() always invokes tickLoop.stop().
        try {
            @SuppressWarnings({"unchecked", "rawtypes"})
            ScheduledFuture<Void> vf = (ScheduledFuture) tickLoop.future();
            getTaskRegistry().registerTask(vf);
        } catch (Throwable ignored) { /* manual shutdown() fallback */ }

        getCommandRegistry().registerCommand(new GravityFlipCommand(this));

        getLogger().at(Level.INFO).log(
                "Gravity Flip enabled — %d region(s) loaded, detector @100ms, gravity inversion active",
                cfg.getRegions().size());
    }

    @Override
    protected void shutdown() {
        // Clear debug shapes on clients BEFORE stopping the tick loop. If the universe is already
        // torn down, world==null and shapes will expire via TTL (acceptable).
        if (regionVisualizer != null) {
            Universe u = Universe.get();
            World w = (u == null) ? null : u.getDefaultWorld();
            if (w != null) regionVisualizer.clearAll(w);
        }
        // Stop the detector BEFORE super.shutdown() so no tick races the plugin teardown.
        if (tickLoop != null) tickLoop.stop();
        // No auto-save contract: mutations made during the session must already have been
        // persisted via configHolder().save() by the command handler that performed them.
        getLogger().at(Level.INFO).log("Gravity Flip disabled");
        super.shutdown();
    }

    /** Showcase zone seeded on first run (10x20x10 box at (0,100,0)..(10,120,10) with Torch_Fire particles). */
    private static GravityFlipRegion buildShowcaseRegion() {
        GravityFlipRegion r = new GravityFlipRegion(
                "demo-gravity-flip",
                new Box(new Vector3d(0, 100, 0), new Vector3d(10, 120, 10)),
                true);
        r.setVerticalForce(0.3);
        r.setVisualMode("Particles");
        r.setVisualParticleId("Torch_Fire");
        r.setVisualParticleDensity(0.3);
        r.setVisualRefreshMs(300);
        return r;
    }

    /** Exposes the region registry to commands and physics code. */
    public RegionRegistry regions() { return registry; }

    /** Per-player wand selection store; returns null until {@link #setup()} has run. */
    public WandSelectionStore wandSelections() { return wandSelectionStore; }

    /**
     * Accessor for the region config holder. SAVE CONTRACT: any caller that mutates
     * {@code configHolder().get().getRegions()} MUST call {@code configHolder().save()} afterwards.
     * {@code Config.get()} returns a SHARED MUTABLE reference; concurrent writers corrupt state —
     * {@code RegionRegistry} snapshots it into an {@code AtomicReference} for tick-loop reads.
     */
    public Config<GravityFlipConfig> configHolder() {
        return configHolder;
    }
}
