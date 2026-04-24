package com.mythlane.gravityflip.physics;

import com.mythlane.gravityflip.region.GravityFlipRegion;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe tracker that decides whether fall damage should be suppressed for a given UUID,
 * based on current in-region membership and a post-exit grace window.
 */
public final class FallDamageGuard {

    private final ConcurrentHashMap<UUID, GravityFlipRegion> currentRegionByUuid =
            new ConcurrentHashMap<>();

    private final ConcurrentHashMap<UUID, Long> exitTimestampByUuid =
            new ConcurrentHashMap<>();

    private final ConcurrentHashMap<UUID, GravityFlipRegion> regionAtExitByUuid =
            new ConcurrentHashMap<>();

    /** Marks an entity as currently inside the given region (clears any stale grace entry). */
    public void markInRegion(UUID uuid, GravityFlipRegion region) {
        if (uuid == null || region == null) return;
        currentRegionByUuid.put(uuid, region);
        // Re-entry discards any stale grace entry — grace is a post-exit concept.
        exitTimestampByUuid.remove(uuid);
        regionAtExitByUuid.remove(uuid);
    }

    /** Records the exit timestamp and the region the entity just left. */
    public void markExit(UUID uuid, GravityFlipRegion region, long nowMs) {
        if (uuid == null || region == null) return;
        currentRegionByUuid.remove(uuid);
        exitTimestampByUuid.put(uuid, nowMs);
        regionAtExitByUuid.put(uuid, region);
    }

    /** Returns true iff fall damage must be cancelled for this UUID at the given time. */
    public boolean shouldSuppressFallDamage(UUID uuid, long nowMs) {
        if (uuid == null) return false;

        GravityFlipRegion current = currentRegionByUuid.get(uuid);
        if (current != null) {
            return !current.isFallDamage();
        }

        Long exitMs = exitTimestampByUuid.get(uuid);
        GravityFlipRegion exitRegion = regionAtExitByUuid.get(uuid);
        if (exitMs == null || exitRegion == null) return false;
        if (exitRegion.isFallDamage()) return false;
        return (nowMs - exitMs) <= exitRegion.getGracePeriodMs();
    }

    // Test hooks (package-private).

    int trackedInRegionCount()  { return currentRegionByUuid.size(); }
    int trackedGraceCount()     { return exitTimestampByUuid.size(); }
}
