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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Tick-driven service that toggles the native {@code PhysicsValues.invertedGravity} flag on every
 * entity present in an enabled {@link GravityFlipRegion}. Mutations are queued via
 * {@code CommandBuffer.replaceComponent(...)} inside a {@code Store.forEachEntityParallel(...)}
 * lambda — the ECS engine commits them on the main thread after the parallel pass.
 *
 * <p>Phase 03-02: in addition to the ECS toggle (still required for items, consumed by
 * {@code ItemPrePhysicsSystem}), we wake up the per-entity cached movement settings:
 * <ul>
 *   <li>Players: {@code MovementManager.setDefaultSettings + applyDefaultSettings + update(packetHandler)}
 *       — sends the {@code UpdateMovementSettings} packet (ID 110) to the client.</li>
 *   <li>NPCs: {@code Role.getActiveMotionController().updatePhysicsValues(PhysicsValues)}
 *       — re-applies {@code MovementManager.MASTER_DEFAULT.apply} on the cached settings.</li>
 * </ul>
 *
 * <p>Dedup: a thread-safe {@link Set}{@code <UUID>} tracks entities flipped at the previous tick.
 * Entities that left an active region are restored to {@code invertedGravity=false} in a second
 * pass (trade-off documented in the plan — second O(N) scan accepted v1).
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
    private final Consumer<Throwable> errorHandler;
    private final Consumer<String> infoHandler;

    // --- Debug diag (throttled counters + per-UUID one-shot) ---
    private final AtomicLong tickCounter = new AtomicLong();
    private final AtomicInteger entitiesInRegionTick = new AtomicInteger();
    private final AtomicInteger playersWokenTick = new AtomicInteger();
    private final AtomicInteger npcsSeenTick = new AtomicInteger();
    private final AtomicInteger npcsRoleNullTick = new AtomicInteger();
    private final AtomicInteger npcsControllerNullTick = new AtomicInteger();
    private final AtomicInteger npcsWokenTick = new AtomicInteger();
    private final AtomicInteger otherEntitiesTick = new AtomicInteger();
    private final AtomicInteger wakeExceptionsTick = new AtomicInteger();
    private final Set<UUID> loggedNpcUuids = ConcurrentHashMap.newKeySet();

    public GravityApplier(Consumer<Throwable> errorHandler) {
        this(errorHandler, null);
    }

    public GravityApplier(Consumer<Throwable> errorHandler, Consumer<String> infoHandler) {
        this.errorHandler = errorHandler == null ? t -> {} : errorHandler;
        this.infoHandler = infoHandler == null ? m -> {} : infoHandler;
    }

    /**
     * Construit un nouveau {@link PhysicsValues} en copiant mass/drag de la source et en fixant
     * {@code invertedGravity=target}. Pure data — pas d'effet de bord.
     *
     * <p>NOTE test : le constructeur statique de {@link PhysicsValues} dépend du runtime Hytale
     * (ModuleRegistry / PluginBase) et échoue hors serveur. La décomposition pure est exposée par
     * {@link #buildFlaggedDecision(double, double, boolean)} pour les tests unitaires — Rule 3
     * fallback documenté dans le plan 03-02 (section Task 1 action).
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
        // THREADING (fix WorldThread assert 2026-04-23) : `Store.forEachEntityParallel` exige
        // d'être initié depuis la WorldThread (assertThread @Store.java:2362). Le tick loop tourne
        // sur `GravityFlip-Detect` (ScheduledExecutorService) → on dispatch tout le travail ECS
        // via `world.execute(Runnable)`. Le CommandBuffer reste utilisé côté mutations, mais
        // ne résout PAS l'assert côté appelant (amendement D-04 du plan 03-01).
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

                boolean inAnyRegion = false;
                for (GravityFlipRegion r : enabledRegions) {
                    if (r.asBox().containsPosition(x, y, z)) { inAnyRegion = true; break; }
                }
                if (!inAnyRegion) return;

                UUID u = uc.getUuid();
                currentlyInRegion.add(u);
                entitiesInRegionTick.incrementAndGet();

                // --- existant (plan 03-01) : flip ECS native ---
                if (!v.isInvertedGravity()) {
                    Ref<EntityStore> ref = chunk.getReferenceTo(index);
                    cmdBuf.replaceComponent(ref, PHYST,
                            new PhysicsValues(v.getMass(), v.getDragCoefficient(), true));
                }

                // --- NOUVEAU (plan 03-02) : wake-up joueur/NPC dans le même lambda ---
                wakePlayerOrNpc(chunk, index, v, true, MMT, PRT, PLT, NPCT);
            });

            // PASS 2 — restore : pour chaque UUID dans previouslyInverted \ currentlyInRegion,
            //          re-localiser l'entité (second scan) et queue le flip OFF via cmdBuf +
            //          wake-up joueur/NPC avec flag=false.
            Set<UUID> toRestore = ConcurrentHashMap.newKeySet();
            toRestore.addAll(previouslyInverted);
            toRestore.removeAll(currentlyInRegion);
            if (!toRestore.isEmpty()) {
                store.forEachEntityParallel(PHYST, (index, chunk, cmdBuf) -> {
                    UUIDComponent uc;
                    PhysicsValues v;
                    try {
                        uc = chunk.getComponent(index, UUIDT);
                        v  = chunk.getComponent(index, PHYST);
                    } catch (Throwable ignored) { return; }
                    if (uc == null || v == null) return;
                    if (!toRestore.contains(uc.getUuid())) return;

                    if (v.isInvertedGravity()) {
                        Ref<EntityStore> ref = chunk.getReferenceTo(index);
                        cmdBuf.replaceComponent(ref, PHYST,
                                new PhysicsValues(v.getMass(), v.getDragCoefficient(), false));
                    }

                    // --- NOUVEAU (plan 03-02) : wake-up joueur/NPC avec flag=false ---
                    wakePlayerOrNpc(chunk, index, v, false, MMT, PRT, PLT, NPCT);
                });
            }

            // Update tracker — ces ops sont sur le tick thread après la fin du pass parallel.
            previouslyInverted.clear();
            previouslyInverted.addAll(currentlyInRegion);

            // --- DEBUG : dump 1×/sec (10 ticks @100ms) ---
            long tick = tickCounter.incrementAndGet();
            if (tick % 10 == 0) {
                int inReg = entitiesInRegionTick.getAndSet(0);
                int players = playersWokenTick.getAndSet(0);
                int npcs = npcsSeenTick.getAndSet(0);
                int roleNull = npcsRoleNullTick.getAndSet(0);
                int ctrlNull = npcsControllerNullTick.getAndSet(0);
                int npcsWoken = npcsWokenTick.getAndSet(0);
                int others = otherEntitiesTick.getAndSet(0);
                int excs = wakeExceptionsTick.getAndSet(0);
                if (inReg > 0 || npcs > 0 || players > 0 || excs > 0) {
                    infoHandler.accept(String.format(
                        "[DBG tick=%d] entitiesInRegion=%d players=%d npcs=%d (roleNull=%d ctrlNull=%d woken=%d) others=%d excs=%d regions=%d",
                        tick, inReg, players, npcs, roleNull, ctrlNull, npcsWoken, others, excs, enabledRegions.size()));
                }
            }
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    /**
     * Wake-up dans le MÊME lambda parallèle :
     *   - joueur (MovementManager + PlayerRef + Player) → setDefaultSettings + applyDefaultSettings + update(ph)
     *   - NPC (NPCEntity avec role non-null et active controller non-null) → updatePhysicsValues(targetValues)
     *   - sinon (items, autres) : no-op (le flip cmdBuf.replaceComponent du pass 1 suffit)
     *
     * <p>On NE relit PAS le PhysicsValues via l'ECS — le cmdBuf n'est pas encore commit. On construit
     * localement le PhysicsValues cible via {@link #buildPhysicsValuesWithFlag}.
     */
    private void wakePlayerOrNpc(
            ArchetypeChunk<EntityStore> chunk, int index,
            PhysicsValues sourceValues, boolean targetFlag,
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
                    playersWokenTick.incrementAndGet();
                } catch (Throwable th) {
                    wakeExceptionsTick.incrementAndGet();
                    errorHandler.accept(th);
                }
                return; // un joueur n'est pas un NPC — court-circuit
            }
        }

        // --- Branche NPC ---
        NPCEntity npc = null;
        try { npc = chunk.getComponent(index, NPCT); } catch (Throwable ignored) {}
        if (npc != null) {
            npcsSeenTick.incrementAndGet();
            try {
                Role role = npc.getRole();
                if (role == null) {
                    npcsRoleNullTick.incrementAndGet();
                } else {
                    MotionController active = role.getActiveMotionController();
                    if (active == null) {
                        npcsControllerNullTick.incrementAndGet();
                        // log one-shot : rôle non-null mais controller null
                        UUIDComponent uc = null;
                        try { uc = chunk.getComponent(index, uuidType()); } catch (Throwable ignored) {}
                        if (uc != null && loggedNpcUuids.add(uc.getUuid())) {
                            infoHandler.accept(String.format(
                                "[DBG npc.ctrlNull] uuid=%s roleClass=%s",
                                uc.getUuid(), role.getClass().getName()));
                        }
                    } else {
                        active.updatePhysicsValues(targetValues);
                        npcsWokenTick.incrementAndGet();

                        // --- NOUVEAU (plan 03-03) : seed forceVelocity.y pour activer le path
                        //     MotionControllerWalk ligne ~881 qui appelle computeNewFallSpeed —
                        //     seule fonction qui HONORE movementSettings.invertedGravity pour NPCs.
                        //     Le path normal WALKING/DESCENDING utilise this.gravity (non-inverse,
                        //     clampé ≥0), d'où l'absence d'effet du flip natif sur les moutons.
                        //     Un seed de +0.1 à chaque tick suffit pour que forceVelocity.y ≠ 0 ;
                        //     ensuite computeNewFallSpeed applique l'accel terminal inversée.
                        //     Au sortie (targetFlag=false), on n'ajoute rien — la damping
                        //     +epsilon (cf. MotionControllerBase line 635-637) zéroe naturellement.
                        if (targetFlag) {
                            try {
                                active.addForce(
                                    new com.hypixel.hytale.math.vector.Vector3d(0, 0.1, 0),
                                    null);
                            } catch (Throwable th) {
                                wakeExceptionsTick.incrementAndGet();
                                errorHandler.accept(th);
                            }
                        }

                        // log one-shot : première fois qu'on voit cet UUID NPC — on dump le controller class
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
                wakeExceptionsTick.incrementAndGet();
                errorHandler.accept(th);
            }
            return;
        }

        // sinon : item / autre — pas de wake-up, le cmdBuf.replaceComponent du pass 1 suffit
        otherEntitiesTick.incrementAndGet();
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
