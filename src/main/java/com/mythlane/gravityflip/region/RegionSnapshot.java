package com.mythlane.gravityflip.region;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import java.util.Collection;
import java.util.Map;

/** Immutable snapshot of entity occupancy across all enabled regions for one {@link World}. */
public interface RegionSnapshot {

    /** Read-only map: enabled region -> entity refs currently inside its AABB. */
    Map<GravityFlipRegion, Collection<Ref<EntityStore>>> byRegion();

    /** World tick id at the time the snapshot was published (best-effort, may be 0 if unavailable). */
    long tickId();

    /** The world this snapshot was taken from. */
    World world();
}
