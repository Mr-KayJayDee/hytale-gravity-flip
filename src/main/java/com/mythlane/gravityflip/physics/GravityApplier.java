package com.mythlane.gravityflip.physics;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementManager;
import com.hypixel.hytale.server.core.io.PacketHandler;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.physics.component.PhysicsValues;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.entities.NPCEntity;
import com.hypixel.hytale.server.npc.movement.controllers.MotionController;
import com.hypixel.hytale.server.npc.role.Role;
import com.mythlane.gravityflip.region.GravityFlipRegion;
import com.mythlane.gravityflip.region.RegionSnapshot;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Tick-driven service that toggles the native {@code PhysicsValues.invertedGravity} flag on every
 * entity present in an enabled {@link GravityFlipRegion}. Mutations are queued via
 * {@code CommandBuffer.replaceComponent(...)} inside a {@code Store.forEachEntityParallel(...)}
 * lambda — the ECS engine commits them on the main thread after the parallel pass.
 *
 * <p>Phase 03-02: wake-ups per-entity :
 * <ul>
 *   <li>Players: {@code MovementManager.setDefaultSettings + applyDefaultSettings + update(packetHandler)}</li>
 *   <li>NPCs: {@code Role.getActiveMotionController().updatePhysicsValues(PhysicsValues)}</li>
 * </ul>
 *
 * <p>Phase 03-03: seed {@code addForce(0, +0.1, 0)} on NPCs each tick in-region to activate
 * {@code computeNewFallSpeed} path which honours {@code invertedGravity}.
 *
 * <p>Phase 03-04:
 * <ul>
 *   <li>Per-region tuning consumed : {@code AffectPlayers} / {@code AffectNpcs} / {@code AffectItems}
 *       filter BEFORE any wake / cmdBuf flip ; {@code VerticalForce} replaces the hardcoded 0.1.</li>
 *   <li>{@link FallDamageGuard} notified on entry (pass 1) and exit (pass 2) with the
 *       first-matched region to drive {@link FallDamageSuppressorSystem}.</li>
 *   <li>Debug throttle logs {@code [DBG tick=...]} removed. One-shot {@code [DBG npc.woken]}
 *       and {@code [DBG npc.ctrlNull]} preserved — useful when diagnosing new NPC role classes.</li>
 * </ul>
 *
 * <p><b>Multi-region precedence :</b> for an entity simultaneously inside N regions, the FIRST
 * region encountered in the iteration of {@code snapshot.byRegion().keySet()} (Java insertion
 * order via the underlying {@code LinkedHashMap}) drives the config values read this tick
 * (VerticalForce, AffectXxx, FallDamage, GracePeriodMs). Rule applies consistently to
 * {@link FallDamageGuard#markInRegion} (same first-matched region) and {@link FallDamageGuard#markExit}
 * (last-known first-matched region at the previous in-region tick).
 */
public final class GravityApplier {
    // Lazy ComponentType holders — pattern identique à RegionRegistry.transform()
    // (évite static-init Hytale PluginBase pendant les tests).
    private static volatile ComponentType<EntityStore, PhysicsValues> physicsType;
    private static volatile ComponentType<EntityStore, UUIDComponent> uuidType;
    private static volatile ComponentType<EntityStore, TransformComponent> transformType;
    private static volatile ComponentType<EntityStore, MovementManager> movementManagerType;
    private static volatile ComponentType<EntityStore, PlayerRef>       playerRefType;
    private static volatile ComponentType<EntityStore, Player>          playerType;
    private static volatile ComponentType<EntityStore, NPCEntity>       npcEntityType;

    private static ComponentType<EntityStore, PhysicsValues> physicsType() {
        ComponentType<EntityStore, PhysicsValues> t = physicsType;
        if (t == null) {
            synchronized (GravityApplier.class) {
                t = physicsType;
                if (t == null) { t = PhysicsValues.getComponentType(); physicsType = t; }
            }
        }
        return t;
    }
    private static ComponentType<EntityStore, UUIDComponent> uuidType() {
        ComponentType<EntityStore, UUIDComponent> t = uuidType;
        if (t == null) {
            synchronized (GravityApplier.class) {
                t = uuidType;
                if (t == null) { t = UUIDComponent.getComponentType(); uuidType = t; }
            }
        }
        return t;
    }
    private static ComponentType<EntityStore, TransformComponent> transformType() {
        ComponentType<EntityStore, TransformComponent> t = transformType;
        if (t == null) {
            synchronized (GravityApplier.class) {
                t = transformType;
                if (t == null) { t = TransformComponent.getComponentType(); transformType = t; }
            }
        }
        return t;
    }
    private static ComponentType<EntityStore, MovementManager> movementManagerType() {
        ComponentType<EntityStore, MovementManager> t = movementManagerType;
        if (t == null) {
            synchronized (GravityApplier.class) {
                t = movementManagerType;
                if (t == null) { t = MovementManager.getComponentType(); movementManagerType = t; }
            }
        }
        return t;
    }
    private static ComponentType<EntityStore, PlayerRef> playerRefType() {
        ComponentType<EntityStore, PlayerRef> t = playerRefType;
        if (t == null) {
            synchronized (GravityApplier.class) {
                t = playerRefType;
                if (t == null) { t = PlayerRef.getComponentType(); playerRefType = t; }
            }
        }
        return t;
    }
    private static ComponentType<EntityStore, Player> playerType() {
        ComponentType<EntityStore, Player> t = playerType;
        if (t == null) {
            synchronized (GravityApplier.class) {
                t = playerType;
                if (t == null) { t = Player.getComponentType(); playerType = t; }
            }
        }
        return t;
    }
    private static ComponentType<EntityStore, NPCEntity> npcEntityType() {
        ComponentType<EntityStore, NPCEntity> t = npcEntityType;
        if (t == null) {
            synchronized (GravityApplier.class) {
                t = npcEntityType;
                if (t == null) { t = NPCEntity.getComponentType(); npcEntityType = t; }
            }
        }
        return t;
    }

    // THREADING: écrit/lu depuis les workers ECS via forEachEntityParallel → ConcurrentHashMap.newKeySet obligatoire.
    private final Set<UUID> previouslyInverted = ConcurrentHashMap.newKeySet();
    /** First-matched region per UUID at the previous tick — consulted in Pass 2 for markExit. */
    private final ConcurrentHashMap<UUID, GravityFlipRegion> lastKnownRegion = new ConcurrentHashMap<>();

    private final Consumer<Throwable> errorHandler;
    private final Consumer<String> infoHandler;
    private final FallDamageGuard guard;

    /** One-shot per-UUID log tracking (diagnostic prod) — retained after Plan 03-04 cleanup. */
    private final Set<UUID> loggedNpcUuids = ConcurrentHashMap.newKeySet();

    public GravityApplier(Consumer<Throwable> errorHandler) {
        this(errorHandler, null, new FallDamageGuard());
    }

    public GravityApplier(Consumer<Throwable> errorHandler, Consumer<String> infoHandler) {
        this(errorHandler, infoHandler, new FallDamageGuard());
    }

    public GravityApplier(Consumer<Throwable> errorHandler, Consumer<String> infoHandler, FallDamageGuard guard) {
        this.errorHandler = errorHandler == null ? t -> {} : errorHandler;
        this.infoHandler = infoHandler == null ? m -> {} : infoHandler;
        this.guard = guard == null ? new FallDamageGuard() : guard;
    }

    /**
     * Construit un nouveau {@link PhysicsValues} en copiant mass/drag de la source et en fixant
     * {@code invertedGravity=target}. Pure data — pas d'effet de bord.
     */
    static PhysicsValues buildPhysicsValuesWithFlag(PhysicsValues source, boolean target) {
        FlaggedDecision d = buildFlaggedDecision(source.getMass(), source.getDragCoefficient(), target);
        return new PhysicsValues(d.mass, d.drag, d.invertedGravity);
    }

    /** Pure-data seam pour tests unitaires (aucune dépendance sur PhysicsValues). */
    static FlaggedDecision buildFlaggedDecision(double mass, double drag, boolean target) {
        return new FlaggedDecision(mass, drag, target);
    }

    /** Holder pure-data pour la décomposition testable de {@link #buildPhysicsValuesWithFlag}. */
    static final class FlaggedDecision {
        final double mass;
        final double drag;
        final boolean invertedGravity;
        FlaggedDecision(double mass, double drag, boolean invertedGravity) {
            this.mass = mass; this.drag = drag; this.invertedGravity = invertedGravity;
        }
    }

    /** Tick entry point. NO-OP si world ou snapshot est null. */
    public void apply(World world, RegionSnapshot snapshot) {
        if (world == null || snapshot == null) return;
        world.execute(() -> applyOnWorldThread(world, snapshot));
    }

    private void applyOnWorldThread(World world, RegionSnapshot snapshot) {
        Collection<GravityFlipRegion> enabledRegions = snapshot.byRegion().keySet();

        try {
            Store<EntityStore> store = world.getEntityStore().getStore();
            ComponentType<EntityStore, PhysicsValues> PHYST = physicsType();
            ComponentType<EntityStore, UUIDComponent>  UUIDT = uuidType();
            ComponentType<EntityStore, TransformComponent> TT = transformType();
            ComponentType<EntityStore, MovementManager> MMT = movementManagerType();
            ComponentType<EntityStore, PlayerRef>       PRT = playerRefType();
            ComponentType<EntityStore, Player>          PLT = playerType();
            ComponentType<EntityStore, NPCEntity>       NPCT = npcEntityType();

            // PASS 1 — pour chaque entité avec PhysicsValues : si dans une région activée, queue le flip ON
            //          via cmdBuf.replaceComponent ET wake-up MovementManager / MotionController.
            Set<UUID> currentlyInRegion = ConcurrentHashMap.newKeySet();
            store.forEachEntityParallel(PHYST, (index, chunk, cmdBuf) -> {
                TransformComponent t;
                UUIDComponent uc;
                PhysicsValues v;
                try {
                    t = chunk.getComponent(index, TT);
                    uc = chunk.getComponent(index, UUIDT);
                    v  = chunk.getComponent(index, PHYST);
                } catch (Throwable ignored) { return; }
                if (t == null || uc == null || v == null) return;

                com.hypixel.hytale.math.vector.Vector3d pos = t.getPosition();
                double x = pos.x, y = pos.y, z = pos.z;

                // First-match wins for multi-region precedence (Plan 03-04).
                GravityFlipRegion matchedRegion = null;
                for (GravityFlipRegion r : enabledRegions) {
                    if (r.asBox().containsPosition(x, y, z)) { matchedRegion = r; break; }
                }
                if (matchedRegion == null) return;

                UUID u = uc.getUuid();

                // --- Plan 03-04 : AffectXxx filters applied BEFORE wake ---
                EntityKind kind = classify(chunk, index, MMT, PRT, PLT, NPCT);
                boolean allowed;
                switch (kind) {
                    case PLAYER: allowed = matchedRegion.isAffectPlayers(); break;
                    case NPC:    allowed = matchedRegion.isAffectNpcs();    break;
                    default:     allowed = matchedRegion.isAffectItems();   break;
                }
                if (!allowed) {
                    // Entité filtrée : ne PAS la compter dans currentlyInRegion, et
                    // ne PAS notifier le guard — le filtre se comporte comme hors-zone.
                    return;
                }

                currentlyInRegion.add(u);
                lastKnownRegion.put(u, matchedRegion);
                guard.markInRegion(u, matchedRegion);

                // --- Flip ECS native (plan 03-01) ---
                if (!v.isInvertedGravity()) {
                    Ref<EntityStore> ref = chunk.getReferenceTo(index);
                    cmdBuf.replaceComponent(ref, PHYST,
                            new PhysicsValues(v.getMass(), v.getDragCoefficient(), true));
                }

                // --- Wake-up joueur/NPC (plan 03-02) + seed VerticalForce (plan 03-03 paramétré 03-04) ---
                wakePlayerOrNpc(chunk, index, v, true, matchedRegion,
                        MMT, PRT, PLT, NPCT);
            });

            // PASS 2 — restore : pour chaque UUID dans previouslyInverted \ currentlyInRegion.
            Set<UUID> toRestore = ConcurrentHashMap.newKeySet();
            toRestore.addAll(previouslyInverted);
            toRestore.removeAll(currentlyInRegion);
            if (!toRestore.isEmpty()) {
                long now = System.currentTimeMillis();
                store.forEachEntityParallel(PHYST, (index, chunk, cmdBuf) -> {
                    UUIDComponent uc;
                    PhysicsValues v;
                    try {
                        uc = chunk.getComponent(index, UUIDT);
                        v  = chunk.getComponent(index, PHYST);
                    } catch (Throwable ignored) { return; }
                    if (uc == null || v == null) return;
                    UUID u = uc.getUuid();
                    if (!toRestore.contains(u)) return;

                    if (v.isInvertedGravity()) {
                        Ref<EntityStore> ref = chunk.getReferenceTo(index);
                        cmdBuf.replaceComponent(ref, PHYST,
                                new PhysicsValues(v.getMass(), v.getDragCoefficient(), false));
                    }

                    // Wake-up avec flag=false pour restaurer les settings natifs.
                    wakePlayerOrNpc(chunk, index, v, false, null, MMT, PRT, PLT, NPCT);

                    // Plan 03-04 : notifier guard.markExit avec la région last-known
                    // (première région matchée au tick précédent).
                    GravityFlipRegion lastRegion = lastKnownRegion.remove(u);
                    if (lastRegion != null) {
                        guard.markExit(u, lastRegion, now);
                    }
                });
            }

            // Update tracker — ces ops sont sur le tick thread après la fin du pass parallel.
            previouslyInverted.clear();
            previouslyInverted.addAll(currentlyInRegion);
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    private enum EntityKind { PLAYER, NPC, OTHER }

    /** Classify the entity at {@code index} into player / NPC / other (items fall into other). */
    private EntityKind classify(ArchetypeChunk<EntityStore> chunk, int index,
                                ComponentType<EntityStore, MovementManager> MMT,
                                ComponentType<EntityStore, PlayerRef>       PRT,
                                ComponentType<EntityStore, Player>          PLT,
                                ComponentType<EntityStore, NPCEntity>       NPCT) {
        try {
            MovementManager mm = chunk.getComponent(index, MMT);
            if (mm != null) {
                PlayerRef pr = null; Player pl = null;
                try { pr = chunk.getComponent(index, PRT); } catch (Throwable ignored) {}
                try { pl = chunk.getComponent(index, PLT); } catch (Throwable ignored) {}
                if (pr != null && pl != null) return EntityKind.PLAYER;
            }
        } catch (Throwable ignored) {}
        try {
            NPCEntity npc = chunk.getComponent(index, NPCT);
            if (npc != null) return EntityKind.NPC;
        } catch (Throwable ignored) {}
        return EntityKind.OTHER;
    }

    /**
     * Wake-up dans le MÊME lambda parallèle :
     *   - joueur (MovementManager + PlayerRef + Player) → setDefaultSettings + applyDefaultSettings + update(ph)
     *   - NPC (NPCEntity avec role non-null et active controller non-null) → updatePhysicsValues(targetValues)
     *   - sinon (items, autres) : no-op (le flip cmdBuf.replaceComponent du pass 1 suffit)
     *
     * <p>Plan 03-04 : le paramètre {@code matchedRegion} (non-null en entrée, null en sortie)
     * fournit {@code VerticalForce} — remplace le hardcode 0.1 du plan 03-03.
     */
    private void wakePlayerOrNpc(
            ArchetypeChunk<EntityStore> chunk, int index,
            PhysicsValues sourceValues, boolean targetFlag,
            GravityFlipRegion matchedRegion,
            ComponentType<EntityStore, MovementManager> MMT,
            ComponentType<EntityStore, PlayerRef>       PRT,
            ComponentType<EntityStore, Player>          PLT,
            ComponentType<EntityStore, NPCEntity>       NPCT) {
        PhysicsValues targetValues = buildPhysicsValuesWithFlag(sourceValues, targetFlag);

        // --- Branche joueur ---
        MovementManager mm = null;
        try { mm = chunk.getComponent(index, MMT); } catch (Throwable ignored) {}
        if (mm != null) {
            PlayerRef pr = null; Player pl = null;
            try { pr = chunk.getComponent(index, PRT); } catch (Throwable ignored) {}
            try { pl = chunk.getComponent(index, PLT); } catch (Throwable ignored) {}
            if (pr != null && pl != null) {
                try {
                    mm.setDefaultSettings(mm.getDefaultSettings(), targetValues, pl.getGameMode());
                    mm.applyDefaultSettings();
                    PacketHandler ph = pr.getPacketHandler();
                    mm.update(ph);
                } catch (Throwable th) {
                    errorHandler.accept(th);
                }
                return; // un joueur n'est pas un NPC
            }
        }

        // --- Branche NPC ---
        NPCEntity npc = null;
        try { npc = chunk.getComponent(index, NPCT); } catch (Throwable ignored) {}
        if (npc != null) {
            try {
                Role role = npc.getRole();
                if (role == null) {
                    // rôle non résolu — rien à faire, no-op
                } else {
                    MotionController active = role.getActiveMotionController();
                    if (active == null) {
                        // log one-shot : rôle non-null mais controller null (utile diag prod)
                        UUIDComponent uc = null;
                        try { uc = chunk.getComponent(index, uuidType()); } catch (Throwable ignored) {}
                        if (uc != null && loggedNpcUuids.add(uc.getUuid())) {
                            infoHandler.accept(String.format(
                                "[DBG npc.ctrlNull] uuid=%s roleClass=%s",
                                uc.getUuid(), role.getClass().getName()));
                        }
                    } else {
                        active.updatePhysicsValues(targetValues);

                        // Plan 03-04 : seed forceVelocity.y paramétré par VerticalForce (remplace
                        // le hardcode 0.1 de Plan 03-03). Uniquement en entrée (targetFlag=true) —
                        // à la sortie le damping natif zéroe forceVelocity.
                        if (targetFlag && matchedRegion != null) {
                            double vf = matchedRegion.getVerticalForce();
                            try {
                                active.addForce(
                                    new com.hypixel.hytale.math.vector.Vector3d(0, vf, 0),
                                    null);
                            } catch (Throwable th) {
                                errorHandler.accept(th);
                            }
                        }

                        // log one-shot : première fois qu'on voit cet UUID NPC
                        UUIDComponent uc = null;
                        try { uc = chunk.getComponent(index, uuidType()); } catch (Throwable ignored) {}
                        if (uc != null && loggedNpcUuids.add(uc.getUuid())) {
                            infoHandler.accept(String.format(
                                "[DBG npc.woken] uuid=%s controllerClass=%s roleClass=%s targetFlag=%s",
                                uc.getUuid(), active.getClass().getName(), role.getClass().getName(), targetFlag));
                        }
                    }
                }
            } catch (Throwable th) {
                errorHandler.accept(th);
            }
            return;
        }

        // sinon : item / autre — no-op
    }

    /** Pure data-diff utilitaire pour tests unitaires (pas de runtime Hytale). */
    public static DiffResult diff(Set<UUID> previous, Set<UUID> current) {
        Set<UUID> toFlip = new HashSet<>(current);
        toFlip.removeAll(previous);
        Set<UUID> toRestore = new HashSet<>(previous);
        toRestore.removeAll(current);
        return new DiffResult(toFlip, toRestore);
    }

    public static final class DiffResult {
        public final Set<UUID> toFlip;
        public final Set<UUID> toRestore;
        DiffResult(Set<UUID> f, Set<UUID> r) { this.toFlip = f; this.toRestore = r; }
    }

    // ---- Test hooks (package-private) ----

    /** Vue immuable du tracker — pour tests unitaires sémantiques (résolution WARNING 2). */
    Set<UUID> previouslyInvertedView() {
        return Collections.unmodifiableSet(previouslyInverted);
    }

    /**
     * Force une valeur du tracker hors runtime ECS — pour tester la sémantique sans dépendre de World/Store.
     * Package-private : NE PAS appeler depuis le code de production.
     */
    void __updateTrackerForTest(Set<UUID> newState) {
        previouslyInverted.clear();
        previouslyInverted.addAll(newState);
    }
}
