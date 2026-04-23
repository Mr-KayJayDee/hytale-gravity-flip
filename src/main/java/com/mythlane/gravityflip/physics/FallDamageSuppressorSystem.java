package com.mythlane.gravityflip.physics;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * ECS {@link DamageEventSystem} that cancels {@link Damage} events of cause {@code Fall}
 * for any entity whose UUID is currently suppressed by {@link FallDamageGuard}.
 *
 * <p>Registered in {@code GravityFlipPlugin.setup()} via
 * {@code getEntityStoreRegistry().registerSystem(new FallDamageSuppressorSystem(guard, errorHandler))}.
 *
 * <p>Dispatched in {@link DamageModule#getInspectDamageGroup()} — same group as
 * {@code FlockMembershipSystems.OnDamageReceived} (reference template), fires during the
 * damage inspection pass before {@code DamageSystems.ApplyDamage} consumes {@code Damage.amount}.
 *
 * <p>FALL_INDEX is resolved lazily via {@code DamageCause.getAssetMap().getIndex("Fall")} and
 * cached for the life of the server — the asset map is built once during {@code EntityModule}
 * setup and stable thereafter.
 */
public final class FallDamageSuppressorSystem extends DamageEventSystem {

    private final FallDamageGuard guard;
    private final Consumer<Throwable> errorHandler;
    private volatile int fallIndexCache = -1;

    public FallDamageSuppressorSystem(FallDamageGuard guard, Consumer<Throwable> errorHandler) {
        this.guard = guard;
        this.errorHandler = errorHandler == null ? t -> {} : errorHandler;
    }

    @Override
    @Nullable
    public SystemGroup<EntityStore> getGroup() {
        return DamageModule.get().getInspectDamageGroup();
    }

    @Override
    @Nonnull
    public Query<EntityStore> getQuery() {
        return Archetype.empty();
    }

    @Override
    public void handle(int index,
                       @Nonnull ArchetypeChunk<EntityStore> chunk,
                       @Nonnull Store<EntityStore> store,
                       @Nonnull CommandBuffer<EntityStore> cmdBuf,
                       @Nonnull Damage damage) {
        try {
            int fall = fallIndex();
            if (fall < 0) return;
            if (damage.getDamageCauseIndex() != fall) return;

            UUIDComponent uc;
            try {
                uc = chunk.getComponent(index, UUIDComponent.getComponentType());
            } catch (Throwable ignored) { return; }
            if (uc == null) return;

            if (guard.shouldSuppressFallDamage(uc.getUuid(), System.currentTimeMillis())) {
                damage.setCancelled(true);
            }
        } catch (Throwable th) {
            errorHandler.accept(th);
        }
    }

    private int fallIndex() {
        int i = fallIndexCache;
        if (i < 0) {
            try {
                i = DamageCause.getAssetMap().getIndex("Fall");
                fallIndexCache = i;
            } catch (Throwable th) {
                errorHandler.accept(th);
                return -1;
            }
        }
        return i;
    }
}
