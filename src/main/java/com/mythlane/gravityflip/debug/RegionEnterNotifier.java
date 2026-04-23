package com.mythlane.gravityflip.debug;

import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.protocol.FormattedMessage;
import com.hypixel.hytale.protocol.packets.interface_.ChatType;
import com.hypixel.hytale.protocol.packets.interface_.ServerMessage;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.mythlane.gravityflip.region.GravityFlipRegion;
import com.mythlane.gravityflip.region.RegionRegistry;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Debug: envoie un message chat au joueur à l'entrée/sortie d'une région gravity-flip.
 * Scan séparé (ECS pass indépendante) — zéro impact sur le pipeline physique.
 */
public final class RegionEnterNotifier {

    private final RegionRegistry registry;
    private final Consumer<Throwable> errorHandler;
    private final Consumer<String> logHandler;
    private final Map<UUID, Set<String>> lastRegions = new ConcurrentHashMap<>();

    public RegionEnterNotifier(RegionRegistry registry, Consumer<Throwable> errorHandler) {
        this(registry, errorHandler, null);
    }

    public RegionEnterNotifier(RegionRegistry registry, Consumer<Throwable> errorHandler,
                               Consumer<String> logHandler) {
        this.registry = registry;
        this.errorHandler = errorHandler == null ? t -> {} : errorHandler;
        this.logHandler = logHandler == null ? s -> {} : logHandler;
    }

    public void tick(World world) {
        if (world == null) return;
        try {
            world.execute(() -> {
                try { doTick(world); } catch (Throwable th) { errorHandler.accept(th); }
            });
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    private void doTick(World world) {
        List<GravityFlipRegion> enabled = new ArrayList<>();
        for (GravityFlipRegion r : registry.all()) if (r.isEnabled()) enabled.add(r);
        if (enabled.isEmpty()) { lastRegions.clear(); return; }

        Store<EntityStore> store = world.getEntityStore().getStore();
        ComponentType<EntityStore, TransformComponent> TRANSFORM = TransformComponent.getComponentType();
        ComponentType<EntityStore, PlayerRef> PLAYER = PlayerRef.getComponentType();

        Map<UUID, Set<String>> current = new ConcurrentHashMap<>();
        Map<UUID, PlayerRef> refs = new ConcurrentHashMap<>();

        store.forEachEntityParallel(TRANSFORM, (index, chunk, cmdBuf) -> {
            PlayerRef pref;
            try { pref = chunk.getComponent(index, PLAYER); }
            catch (Throwable t) { return; }
            if (pref == null) return;

            TransformComponent tc = chunk.getComponent(index, TRANSFORM);
            com.hypixel.hytale.math.vector.Vector3d pos = tc.getPosition();
            double x = pos.x, y = pos.y, z = pos.z;

            UUID uuid = pref.getUuid();
            refs.putIfAbsent(uuid, pref);
            Set<String> hit = current.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet());
            for (GravityFlipRegion r : enabled) {
                Box box = r.asBox();
                if (box.containsPosition(x, y, z)) hit.add(r.getName());
            }
        });

        // Diff & chat
        for (Map.Entry<UUID, Set<String>> e : current.entrySet()) {
            UUID uuid = e.getKey();
            Set<String> now = e.getValue();
            Set<String> prev = lastRegions.getOrDefault(uuid, Set.of());
            PlayerRef pref = refs.get(uuid);
            if (pref == null) continue;

            Set<String> entered = new HashSet<>(now);
            entered.removeAll(prev);
            for (String rn : entered) {
                GravityFlipRegion region = findByName(enabled, rn);
                if (region != null) sendEnter(pref, region);
            }

            Set<String> exited = new HashSet<>(prev);
            exited.removeAll(now);
            for (String rn : exited) sendExit(pref, rn);
        }

        // Update last state: replace with current, drop entries for players now in no region
        lastRegions.clear();
        for (Map.Entry<UUID, Set<String>> e : current.entrySet()) {
            if (!e.getValue().isEmpty()) lastRegions.put(e.getKey(), new HashSet<>(e.getValue()));
        }
    }

    private static GravityFlipRegion findByName(List<GravityFlipRegion> list, String name) {
        for (GravityFlipRegion r : list) if (r.getName().equals(name)) return r;
        return null;
    }

    private void sendEnter(PlayerRef pref, GravityFlipRegion r) {
        String msg = String.format(
                "[GF] ENTER %s | Mode=%s | Particle=%s | Density=%.2f | Force=%.2f | FallDmg=%s | Grace=%dms",
                r.getName(),
                r.getVisualMode(),
                r.getVisualParticleId(),
                r.getVisualParticleDensity(),
                r.getVerticalForce(),
                r.isFallDamage(),
                r.getGracePeriodMs());
        sendChat(pref, msg);
        try { logHandler.accept(pref.getUsername() + " " + msg); } catch (Throwable t) { errorHandler.accept(t); }
    }

    private void sendExit(PlayerRef pref, String regionName) {
        String msg = "[GF] EXIT " + regionName;
        sendChat(pref, msg);
        try { logHandler.accept(pref.getUsername() + " " + msg); } catch (Throwable t) { errorHandler.accept(t); }
    }

    private void sendChat(PlayerRef pref, String text) {
        try {
            FormattedMessage fm = new FormattedMessage();
            fm.rawText = text;
            pref.getPacketHandler().writeNoCache(new ServerMessage(ChatType.Chat, fm));
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }
}
