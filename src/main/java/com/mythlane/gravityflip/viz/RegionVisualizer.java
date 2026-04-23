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
 * Plan 03-05 + 03-06 : service qui émet soit des cubes {@link DebugUtils} (modes
 * Outline/Faces/Both) soit des particules le long des 12 arêtes de l'AABB
 * (mode Particles) pour matérialiser chaque région de gravity-flip côté clients.
 * Ne crée aucun scheduler ; {@link #visualize(World, RegionSnapshot)} est appelé
 * à chaque tick par {@code RegionTickLoop}, avec throttling par région via
 * {@code VisualRefreshMs}.
 *
 * <p><b>Mapping VisualMode → render path</b> :
 * <ul>
 *   <li>{@code "Outline"} → {@link DebugUtils} cube avec {@link DebugUtils#FLAG_NO_SOLID}.</li>
 *   <li>{@code "Faces"}   → {@link DebugUtils} cube avec {@link DebugUtils#FLAG_NO_WIREFRAME}.</li>
 *   <li>{@code "Both"}    → {@link DebugUtils} cube avec {@link DebugUtils#FLAG_NONE}.</li>
 *   <li>{@code "Particles"} → particules le long des 12 arêtes AABB (Plan 03-06).</li>
 *   <li>{@code "None"}    → skip (aucune émission).</li>
 *   <li>autre / null      → fallback {@code "Outline"}.</li>
 * </ul>
 *
 * <p><b>Particles render path (03-06)</b> : on n'utilise pas
 * {@code ParticleUtil.spawnParticleEffect} directement car sa signature exige un
 * {@code ComponentAccessor<EntityStore>} non trivial à résoudre depuis un
 * {@code world.execute(...)} lambda côté plugin. À la place, on émet le packet
 * {@link SpawnParticleSystem} directement vers {@code world.getPlayerRefs()}
 * (exact même pattern que {@link DebugUtils#add} — cf. lignes 59-61 du
 * décompilé). L'accessor n'est utilisé par ParticleUtil que pour résoudre les
 * {@code PlayerRef} via {@code SpatialResource} ; puisque {@code World} expose
 * déjà les {@code PlayerRef} directement, ce raccourci est sémantiquement
 * équivalent pour un broadcast world-wide.
 *
 * <p><b>Runtime id validation</b> : avant la première émission pour un
 * {@code VisualParticleId} donné, on vérifie que l'id existe dans
 * {@code ParticleSystem.getAssetMap()} (pattern précédent :
 * {@code ParticleSystemExistsValidator}). Id invalide → warning loggé une fois
 * via {@code errorHandler}, fallback sur {@value #DEFAULT_PARTICLE_ID}.
 *
 * <p><b>Threading</b> : {@code lastEmitMs} est un {@link ConcurrentHashMap} car
 * {@code RegionTickLoop} tourne sur un thread daemon séparé. Les émissions
 * packet sont wrappées dans {@code world.execute(...)} pour respecter l'assert
 * WorldThread (pattern identique à {@code RegionRegistry.refreshFor}).
 *
 * <p><b>Anti-DoS</b> : {@code VisualRefreshMs} est clampé à un plancher pour
 * empêcher une valeur pathologique de saturer les clients. {@code density} est
 * clampé côté {@link ParticleEdgeEmitter} à {@code [0.1, 10.0]}.
 */
public final class RegionVisualizer {

    /** Plancher anti-DoS sur {@code VisualRefreshMs} (threat T-03-05-03). */
    static final int MIN_REFRESH_MS = 100;

    /** Fallback asset-id lorsqu'une VisualParticleId invalide est détectée. */
    public static final String DEFAULT_PARTICLE_ID = "Torch_Fire";

    /** Testability: DebugUtils emitter injectable (prod = {@link DebugUtils#add} wrapper). */
    @FunctionalInterface
    public interface DebugEmitter {
        void emit(World world, DebugShape shape, Matrix4d matrix,
                  Vector3f color, float opacity, float time, int flags);
    }

    /** Testability: particle emitter injectable (prod = direct-packet broadcast). */
    @FunctionalInterface
    public interface ParticleEmitter {
        void emit(World world, String id, Vector3d pos);
    }

    /** Testability: executor injectable (prod = {@code world::execute}). */
    @FunctionalInterface
    public interface WorldExecutor {
        void execute(World world, Runnable r);
    }

    private static final DebugEmitter DEFAULT_DEBUG_EMITTER =
            (world, shape, matrix, color, opacity, time, flags) ->
                    DebugUtils.add(world, shape, matrix, color, opacity, time, flags);

    /**
     * Prod particle emitter : broadcast direct de {@link SpawnParticleSystem} à
     * {@code world.getPlayerRefs()} (sans ComponentAccessor — voir javadoc de classe).
     */
    private static final ParticleEmitter DEFAULT_PARTICLE_EMITTER =
            (world, id, pos) -> {
                SpawnParticleSystem packet = new SpawnParticleSystem(
                        id,
                        new Position(pos.x, pos.y, pos.z),
                        null,   // no rotation
                        1.0f,   // default scale
                        null);  // no color override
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
    /** Ids déjà warned comme invalides — évite le log-spam par tick. */
    private final KeySetView<String, Boolean> warnedInvalidIds = ConcurrentHashMap.newKeySet();
    /** Memoisation de resolveParticleId : requested id → resolved id (valid or fallback). */
    private final Map<String, String> resolvedIdCache = new ConcurrentHashMap<>();

    public RegionVisualizer(Consumer<Throwable> errorHandler) {
        this(errorHandler, DEFAULT_DEBUG_EMITTER, DEFAULT_PARTICLE_EMITTER,
                DEFAULT_EXECUTOR, System::currentTimeMillis);
    }

    /** Package-private ctor pour tests (emitter DebugUtils + executor + clock injectés). */
    RegionVisualizer(Consumer<Throwable> errorHandler,
                     DebugEmitter emitter,
                     WorldExecutor executor,
                     LongSupplier clock) {
        this(errorHandler, emitter, DEFAULT_PARTICLE_EMITTER, executor, clock);
    }

    /** Package-private ctor pour tests (tous les emitters + executor + clock injectés). */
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

    /**
     * Émet la visualisation debug pour chaque région éligible du {@code snapshot},
     * en respectant mode / couleur / opacity / throttling. Ne propage aucune
     * exception : tout throw est routé vers l'errorHandler (le tick ne doit pas mourir).
     */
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

    /**
     * Runtime validation de {@code VisualParticleId}. Id valide → retourne tel quel.
     * Id inconnu → warn-once (dédup via {@link #warnedInvalidIds}) et fallback
     * sur {@link #DEFAULT_PARTICLE_ID}. Si la validation elle-même throw (ex :
     * AssetMap indisponible hors contexte serveur), on laisse passer l'id tel quel
     * (fail-open — le serveur loggera l'erreur par packet si vraiment cassé).
     */
    String resolveParticleId(String requested) {
        if (requested == null || requested.isEmpty()) {
            return DEFAULT_PARTICLE_ID;
        }
        String cached = resolvedIdCache.get(requested);
        if (cached != null) return cached;
        String resolved;
        try {
            if (ParticleSystem.getAssetMap().getAsset(requested) != null) {
                resolved = requested;
            } else {
                if (warnedInvalidIds.add(requested)) {
                    java.util.logging.Logger.getLogger(RegionVisualizer.class.getName())
                            .warning("[RegionVisualizer] Unknown VisualParticleId '" + requested
                                    + "' — falling back to '" + DEFAULT_PARTICLE_ID + "'");
                }
                resolved = DEFAULT_PARTICLE_ID;
            }
        } catch (Throwable th) {
            // AssetMap indisponible (tests hors serveur) — fail-open sans caching
            // (le premier appel prod bootera le cache avec la valeur définitive).
            return requested;
        }
        resolvedIdCache.put(requested, resolved);
        return resolved;
    }

    /** Clear immédiat de toutes les shapes debug côté clients (appelé au shutdown). */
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

    // ---------- helpers (package-private pour tests) ----------

    /** Parse {@code #RRGGBB} → Vector3f(r/255, g/255, b/255) ; fallback COLOR_CYAN sur toute erreur. */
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

    /** Normalise le mode : inconnu/null → "Outline". */
    static String normalizeMode(String mode) {
        if ("Outline".equals(mode) || "Faces".equals(mode) || "Both".equals(mode)
                || "None".equals(mode) || "Particles".equals(mode)) {
            return mode;
        }
        return "Outline";
    }

    /** Mapping VisualMode → flags DebugUtils. "None"/"Particles" n'utilisent pas les flags. */
    static int flagsForMode(String mode) {
        switch (normalizeMode(mode)) {
            case "Faces":   return DebugUtils.FLAG_NO_WIREFRAME;
            case "Both":    return DebugUtils.FLAG_NONE;
            case "None":    return DebugUtils.FLAG_NONE; // sentinel — caller skip avant.
            case "Particles": return DebugUtils.FLAG_NONE; // unused — particles ne passent pas par DebugUtils.
            case "Outline":
            default:        return DebugUtils.FLAG_NO_SOLID;
        }
    }

    /** Identity.translate(center).scale(sizeX, sizeY, sizeZ) pour une Box non-cubique. */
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
