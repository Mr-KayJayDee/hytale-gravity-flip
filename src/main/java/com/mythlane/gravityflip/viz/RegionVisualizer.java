package com.mythlane.gravityflip.viz;

import com.hypixel.hytale.math.matrix.Matrix4d;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.math.vector.Vector3f;
import com.hypixel.hytale.protocol.DebugShape;
import com.hypixel.hytale.protocol.Position;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.packets.world.SpawnParticleSystem;
import com.hypixel.hytale.server.core.asset.type.particle.config.ParticleSystem;
import com.hypixel.hytale.server.core.modules.debug.DebugUtils;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.mythlane.gravityflip.region.GravityFlipRegion;
import com.mythlane.gravityflip.region.RegionSnapshot;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentHashMap.KeySetView;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Emits either DebugUtils cubes (Outline/Faces/Both modes) or edge particles (Particles mode)
 * to materialise each gravity-flip region on clients. Throttled per-region via VisualRefreshMs.
 */
public final class RegionVisualizer {

    /** Anti-DoS floor on VisualRefreshMs. */
    static final int MIN_REFRESH_MS = 100;

    /** Fallback asset id used when an invalid VisualParticleId is detected. */
    public static final String DEFAULT_PARTICLE_ID = "Torch_Fire";

    /** Testability: injectable DebugUtils emitter (prod = {@link DebugUtils#add} wrapper). */
    @FunctionalInterface
    public interface DebugEmitter {
        void emit(World world, DebugShape shape, Matrix4d matrix,
                  Vector3f color, float opacity, float time, int flags);
    }

    /** Testability: injectable particle emitter (prod = direct-packet broadcast). */
    @FunctionalInterface
    public interface ParticleEmitter {
        void emit(World world, String id, Vector3d pos);
    }

    /** Testability: injectable world executor (prod = {@code world::execute}). */
    @FunctionalInterface
    public interface WorldExecutor {
        void execute(World world, Runnable r);
    }

    private static final DebugEmitter DEFAULT_DEBUG_EMITTER =
            (world, shape, matrix, color, opacity, time, flags) ->
                    DebugUtils.add(world, shape, matrix, color, opacity, time, flags);

    // Direct SpawnParticleSystem broadcast to world.getPlayerRefs() — avoids needing a
    // ComponentAccessor inside a world.execute(...) lambda.
    private static final ParticleEmitter DEFAULT_PARTICLE_EMITTER =
            (world, id, pos) -> {
                SpawnParticleSystem packet = new SpawnParticleSystem(
                        id,
                        new Position(pos.x, pos.y, pos.z),
                        null,
                        1.0f,
                        null);
                for (PlayerRef playerRef : world.getPlayerRefs()) {
                    playerRef.getPacketHandler().writeNoCache(packet);
                }
            };

    private static final WorldExecutor DEFAULT_EXECUTOR =
            (world, r) -> world.execute(r);

    private final Consumer<Throwable> errorHandler;
    private final DebugEmitter emitter;
    private final ParticleEmitter particleEmitter;
    private final WorldExecutor executor;
    private final LongSupplier clock;
    private final Map<String, Long> lastEmitMs = new ConcurrentHashMap<>();
    /** Ids already warned as invalid — avoids log spam per tick. */
    private final KeySetView<String, Boolean> warnedInvalidIds = ConcurrentHashMap.newKeySet();

    public RegionVisualizer(Consumer<Throwable> errorHandler) {
        this(errorHandler, DEFAULT_DEBUG_EMITTER, DEFAULT_PARTICLE_EMITTER,
                DEFAULT_EXECUTOR, System::currentTimeMillis);
    }

    RegionVisualizer(Consumer<Throwable> errorHandler,
                     DebugEmitter emitter,
                     WorldExecutor executor,
                     LongSupplier clock) {
        this(errorHandler, emitter, DEFAULT_PARTICLE_EMITTER, executor, clock);
    }

    RegionVisualizer(Consumer<Throwable> errorHandler,
                     DebugEmitter emitter,
                     ParticleEmitter particleEmitter,
                     WorldExecutor executor,
                     LongSupplier clock) {
        this.errorHandler = errorHandler == null ? t -> {} : errorHandler;
        this.emitter = emitter;
        this.particleEmitter = particleEmitter;
        this.executor = executor;
        this.clock = clock;
    }

    /** Emits debug visualisation for each eligible region in the snapshot; never throws. */
    public void visualize(World world, RegionSnapshot snapshot) {
        if (snapshot == null) return;
        try {
            Map<GravityFlipRegion, ?> byRegion = snapshot.byRegion();
            if (byRegion == null) return;
            for (GravityFlipRegion r : byRegion.keySet()) {
                emitOne(world, r);
            }
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    private void emitOne(World world, GravityFlipRegion r) {
        if (r == null || !r.isEnabled()) return;
        String mode = normalizeMode(r.getVisualMode());
        if ("None".equals(mode)) return;

        int refreshMs = Math.max(MIN_REFRESH_MS, r.getVisualRefreshMs());
        long now = clock.getAsLong();
        Long last = lastEmitMs.get(r.getName());
        if (last != null && (now - last) < refreshMs) return;
        lastEmitMs.put(r.getName(), now);

        if ("Particles".equals(mode)) {
            emitParticles(world, r);
        } else {
            emitDebugCube(world, r, mode, refreshMs);
        }
    }

    private void emitDebugCube(World world, GravityFlipRegion r, String mode, int refreshMs) {
        int flags = flagsForMode(mode);
        Vector3f color = parseColor(r.getVisualColor());
        Matrix4d matrix = matrixFromBox(r.getBox());
        // TTL = refreshMs * 1.2 to avoid flicker between emissions.
        float ttlSeconds = refreshMs * 1.2f / 1000f;
        float opacity = (float) clamp(r.getVisualOpacity(), 0.0, 1.0);

        try {
            executor.execute(world, () -> {
                try {
                    emitter.emit(world, DebugShape.Cube, matrix, color, opacity, ttlSeconds, flags);
                } catch (Throwable th) {
                    errorHandler.accept(th);
                }
            });
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    private void emitParticles(World world, GravityFlipRegion r) {
        List<Vector3d> points = ParticleEdgeEmitter.edgePoints(r.getBox(), r.getVisualParticleDensity());
        String requested = r.getVisualParticleId();
        String particleId = resolveParticleId(requested);

        try {
            executor.execute(world, () -> {
                for (Vector3d p : points) {
                    try {
                        particleEmitter.emit(world, particleId, p);
                    } catch (Throwable th) {
                        errorHandler.accept(th);
                    }
                }
            });
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    /** Validates {@code VisualParticleId} against the asset map; warns once and falls back to the default id on unknown. */
    String resolveParticleId(String requested) {
        if (requested == null || requested.isEmpty()) {
            return DEFAULT_PARTICLE_ID;
        }
        try {
            if (ParticleSystem.getAssetMap().getAsset(requested) != null) {
                return requested;
            }
            if (warnedInvalidIds.add(requested)) {
                java.util.logging.Logger.getLogger(RegionVisualizer.class.getName())
                        .warning("[RegionVisualizer] Unknown VisualParticleId '" + requested
                                + "' — falling back to '" + DEFAULT_PARTICLE_ID + "'");
            }
            return DEFAULT_PARTICLE_ID;
        } catch (Throwable th) {
            // AssetMap unavailable (tests outside server runtime) — fail-open.
            return requested;
        }
    }

    /** Clears every debug shape on clients (called at shutdown). */
    public void clearAll(World world) {
        if (world == null) return;
        try {
            executor.execute(world, () -> {
                try {
                    DebugUtils.clear(world);
                } catch (Throwable th) {
                    errorHandler.accept(th);
                }
            });
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    // Helpers (package-private for tests).

    /** Parses {@code #RRGGBB} into a normalised Vector3f; falls back to cyan on any parse error. */
    static Vector3f parseColor(String hex) {
        if (hex == null || hex.length() != 7 || hex.charAt(0) != '#') {
            return new Vector3f(DebugUtils.COLOR_CYAN);
        }
        try {
            int r = Integer.parseInt(hex.substring(1, 3), 16);
            int g = Integer.parseInt(hex.substring(3, 5), 16);
            int b = Integer.parseInt(hex.substring(5, 7), 16);
            return new Vector3f(r / 255.0f, g / 255.0f, b / 255.0f);
        } catch (NumberFormatException e) {
            return new Vector3f(DebugUtils.COLOR_CYAN);
        }
    }

    /** Normalises the mode; unknown/null falls back to "Outline". */
    static String normalizeMode(String mode) {
        if ("Outline".equals(mode) || "Faces".equals(mode) || "Both".equals(mode)
                || "None".equals(mode) || "Particles".equals(mode)) {
            return mode;
        }
        return "Outline";
    }

    /** Maps VisualMode to DebugUtils flags. "None"/"Particles" do not use the flags. */
    static int flagsForMode(String mode) {
        switch (normalizeMode(mode)) {
            case "Faces":   return DebugUtils.FLAG_NO_WIREFRAME;
            case "Both":    return DebugUtils.FLAG_NONE;
            case "None":    return DebugUtils.FLAG_NONE;
            case "Particles": return DebugUtils.FLAG_NONE;
            case "Outline":
            default:        return DebugUtils.FLAG_NO_SOLID;
        }
    }

    /** Identity.translate(center).scale(sizeX, sizeY, sizeZ) for a non-cubic box. */
    static Matrix4d matrixFromBox(Box box) {
        Vector3d min = box.min;
        Vector3d max = box.max;
        double cx = (min.x + max.x) * 0.5;
        double cy = (min.y + max.y) * 0.5;
        double cz = (min.z + max.z) * 0.5;
        double sx = max.x - min.x;
        double sy = max.y - min.y;
        double sz = max.z - min.z;
        Matrix4d m = new Matrix4d();
        m.identity();
        m.translate(cx, cy, cz);
        m.scale(sx, sy, sz);
        return m;
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
