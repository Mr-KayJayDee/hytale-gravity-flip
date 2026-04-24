package com.mythlane.gravityflip.region;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.mythlane.gravityflip.config.GravityFlipConfig;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-math + concurrency tests for {@link RegionRegistry}. Snapshot tests use the package-private
 * publishSnapshotByKey / currentSnapshotByKey hooks because Mockito cannot mock World under JDK 25.
 */
class RegionRegistryTest {

    private Box box() {
        return new Box(new Vector3d(0, 0, 0), new Vector3d(10, 10, 10));
    }

    @Test
    void newRegistryIsEmpty() {
        RegionRegistry reg = new RegionRegistry(new GravityFlipConfig());
        assertTrue(reg.all().isEmpty());
        assertNull(reg.currentSnapshot(null));
        assertNull(reg.currentSnapshotByKey(new Object()));
    }

    @Test
    void addThenRejectDuplicateName() {
        RegionRegistry reg = new RegionRegistry(new GravityFlipConfig());
        reg.add(new GravityFlipRegion("a", box(), true));
        assertEquals(1, reg.all().size());
        assertThrows(IllegalArgumentException.class,
                () -> reg.add(new GravityFlipRegion("a", box(), true)));
    }

    @Test
    void setEnabledFlipsFlag_unknownReturnsFalse() {
        RegionRegistry reg = new RegionRegistry(new GravityFlipConfig());
        reg.add(new GravityFlipRegion("a", box(), true));
        assertTrue(reg.setEnabled("a", false));
        assertFalse(reg.all().iterator().next().isEnabled());
        assertFalse(reg.setEnabled("ghost", true));
    }

    @Test
    void removeReturnsTrueOnceThenFalse() {
        RegionRegistry reg = new RegionRegistry(new GravityFlipConfig());
        reg.add(new GravityFlipRegion("a", box(), true));
        assertTrue(reg.remove("a"));
        assertFalse(reg.remove("a"));
        assertTrue(reg.all().isEmpty());
    }

    @Test
    void publishSnapshotIsReadable_withMatchingKeys_andPositiveTickId() {
        RegionRegistry reg = new RegionRegistry(new GravityFlipConfig());
        Object key = new Object();
        GravityFlipRegion r = new GravityFlipRegion("a", box(), true);
        Map<GravityFlipRegion, Collection<Ref<EntityStore>>> byRegion = new HashMap<>();
        byRegion.put(r, new java.util.ArrayList<>());
        RegionSnapshot snap = new StubSnapshot(byRegion, 42L);
        reg.publishSnapshotByKey(key, snap);

        RegionSnapshot got = reg.currentSnapshotByKey(key);
        assertNotNull(got);
        assertTrue(got.byRegion().containsKey(r));
        assertEquals(42L, got.tickId());
    }

    @Test
    void publishOnThreadAIsVisibleOnThreadB() throws Exception {
        RegionRegistry reg = new RegionRegistry(new GravityFlipConfig());
        Object key = new Object();
        CountDownLatch published = new CountDownLatch(1);
        AtomicReference<RegionSnapshot> readBack = new AtomicReference<>();

        Thread writer = new Thread(() -> {
            reg.publishSnapshotByKey(key, new StubSnapshot(new HashMap<>(), 7L));
            published.countDown();
        });
        Thread reader = new Thread(() -> {
            try {
                published.await(2, TimeUnit.SECONDS);
                readBack.set(reg.currentSnapshotByKey(key));
            } catch (InterruptedException ignored) {}
        });
        writer.start(); reader.start();
        writer.join(2000); reader.join(2000);

        assertNotNull(readBack.get());
        assertEquals(7L, readBack.get().tickId());
    }

    @Test
    void refreshFromConfigAtomicallySwapsRegionList() {
        GravityFlipConfig cfg = new GravityFlipConfig();
        cfg.getRegions().add(new GravityFlipRegion("a", box(), true));
        RegionRegistry reg = new RegionRegistry(cfg);

        var before = reg.enabled();
        assertEquals(1, before.size());

        cfg.getRegions().add(new GravityFlipRegion("b", box(), true));
        reg.refreshFromConfig(cfg);

        var after = reg.enabled();
        assertEquals(2, after.size());
        // The previously-captured list must NOT have been mutated under the reader.
        assertEquals(1, before.size());
    }

    private static final class StubSnapshot implements RegionSnapshot {
        private final Map<GravityFlipRegion, Collection<Ref<EntityStore>>> by;
        private final long tick;
        StubSnapshot(Map<GravityFlipRegion, Collection<Ref<EntityStore>>> by, long tick) {
            this.by = by; this.tick = tick;
        }
        @Override public Map<GravityFlipRegion, Collection<Ref<EntityStore>>> byRegion() { return by; }
        @Override public long tickId() { return tick; }
        @Override public World world() { return null; }
    }
}
