package com.mythlane.gravityflip.region;

import com.hypixel.hytale.codec.ExtraInfo;
import com.hypixel.hytale.math.shape.Box;
import org.bson.BsonValue;
import com.hypixel.hytale.math.vector.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Round-trip tests for {@link GravityFlipRegion#CODEC} covering legacy + optional tuning + visualization fields. */
class GravityFlipRegionCodecTest {

    @Test
    void roundTripPreservesNameBoxEnabled() {
        GravityFlipRegion src = new GravityFlipRegion(
                "zone1",
                new Box(new Vector3d(1, 2, 3), new Vector3d(4, 5, 6)),
                true);

        GravityFlipRegion decoded = roundTrip(src);

        assertEquals("zone1", decoded.getName());
        assertNotNull(decoded.getBox());
        assertEquals(1.0, decoded.getMin().x);
        assertEquals(2.0, decoded.getMin().y);
        assertEquals(3.0, decoded.getMin().z);
        assertEquals(4.0, decoded.getMax().x);
        assertEquals(5.0, decoded.getMax().y);
        assertEquals(6.0, decoded.getMax().z);
        assertTrue(decoded.isEnabled());
    }

    @Test
    void roundTripPreservesEnabledFalse() {
        GravityFlipRegion src = new GravityFlipRegion(
                "off-zone",
                new Box(new Vector3d(0, 0, 0), new Vector3d(1, 1, 1)),
                false);

        GravityFlipRegion decoded = roundTrip(src);

        assertEquals("off-zone", decoded.getName());
        assertFalse(decoded.isEnabled(), "default-true field must not clobber loaded false");
    }

    @Test
    void roundTripPreservesEmptyName() {
        GravityFlipRegion src = new GravityFlipRegion(
                "",
                new Box(new Vector3d(0, 0, 0), new Vector3d(1, 1, 1)),
                true);

        GravityFlipRegion decoded = roundTrip(src);

        assertNotNull(decoded.getName());
        assertEquals("", decoded.getName(), "empty name must survive round-trip without substitution");
    }

    @Test
    void roundTripPreservesDefaultsWhenNewFieldsAbsent() {
        // Legacy 3-arg constructor simulates an old regions.json.
        GravityFlipRegion src = new GravityFlipRegion(
                "legacy",
                new Box(new Vector3d(0, 0, 0), new Vector3d(1, 1, 1)),
                true);

        GravityFlipRegion decoded = roundTrip(src);

        assertFalse(decoded.isFallDamage(), "default FallDamage=false");
        assertEquals(2500, decoded.getGracePeriodMs(), "default GracePeriodMs=2500");
        assertEquals(0.1, decoded.getVerticalForce(), 1e-9, "default VerticalForce=0.1");
        assertTrue(decoded.isAffectPlayers(), "default AffectPlayers=true");
        assertTrue(decoded.isAffectNpcs(), "default AffectNpcs=true");
        assertTrue(decoded.isAffectItems(), "default AffectItems=true");
    }

    @Test
    void roundTripFallDamageTrue() {
        GravityFlipRegion src = baseRegion();
        src.setFallDamage(true);
        GravityFlipRegion decoded = roundTrip(src);
        assertTrue(decoded.isFallDamage());
    }

    @Test
    void roundTripGracePeriodCustom() {
        GravityFlipRegion src = baseRegion();
        src.setGracePeriodMs(5000);
        GravityFlipRegion decoded = roundTrip(src);
        assertEquals(5000, decoded.getGracePeriodMs());
    }

    @Test
    void roundTripVerticalForceCustom() {
        GravityFlipRegion src = baseRegion();
        src.setVerticalForce(0.5);
        GravityFlipRegion decoded = roundTrip(src);
        assertEquals(0.5, decoded.getVerticalForce(), 1e-9);
    }

    @Test
    void roundTripAffectPlayersFalse() {
        GravityFlipRegion src = baseRegion();
        src.setAffectPlayers(false);
        GravityFlipRegion decoded = roundTrip(src);
        assertFalse(decoded.isAffectPlayers());
        assertTrue(decoded.isAffectNpcs());
        assertTrue(decoded.isAffectItems());
    }

    @Test
    void roundTripAllNewFieldsCustom() {
        GravityFlipRegion src = baseRegion();
        src.setFallDamage(true);
        src.setGracePeriodMs(1234);
        src.setVerticalForce(0.75);
        src.setAffectPlayers(false);
        src.setAffectNpcs(false);
        src.setAffectItems(false);

        GravityFlipRegion decoded = roundTrip(src);

        assertTrue(decoded.isFallDamage());
        assertEquals(1234, decoded.getGracePeriodMs());
        assertEquals(0.75, decoded.getVerticalForce(), 1e-9);
        assertFalse(decoded.isAffectPlayers());
        assertFalse(decoded.isAffectNpcs());
        assertFalse(decoded.isAffectItems());
    }

    @Test
    void roundTripPreservesVisualFields() {
        GravityFlipRegion src = baseRegion();
        src.setVisualColor("#FF8800");
        src.setVisualMode("Faces");
        src.setVisualRefreshMs(500);
        src.setVisualOpacity(0.75);

        GravityFlipRegion decoded = roundTrip(src);

        assertEquals("#FF8800", decoded.getVisualColor());
        assertEquals("Faces", decoded.getVisualMode());
        assertEquals(500, decoded.getVisualRefreshMs());
        assertEquals(0.75, decoded.getVisualOpacity(), 1e-9);
    }

    @Test
    void roundTripPreservesVisualDefaultsWhenFieldsAbsent() {
        GravityFlipRegion src = new GravityFlipRegion(
                "legacy-viz",
                new Box(new Vector3d(0, 0, 0), new Vector3d(1, 1, 1)),
                true);

        GravityFlipRegion decoded = roundTrip(src);

        assertEquals("#00FFFF", decoded.getVisualColor(), "default VisualColor=#00FFFF (cyan)");
        assertEquals("Outline", decoded.getVisualMode(), "default VisualMode=Outline");
        assertEquals(1000, decoded.getVisualRefreshMs(), "default VisualRefreshMs=1000");
        assertEquals(0.5, decoded.getVisualOpacity(), 1e-9, "default VisualOpacity=0.5");
    }

    private static GravityFlipRegion baseRegion() {
        return new GravityFlipRegion(
                "r",
                new Box(new Vector3d(0, 0, 0), new Vector3d(1, 1, 1)),
                true);
    }

    private static GravityFlipRegion roundTrip(GravityFlipRegion src) {
        ExtraInfo info = new ExtraInfo();
        BsonValue encoded = GravityFlipRegion.CODEC.encode(src, info);
        return GravityFlipRegion.CODEC.decode(encoded, info);
    }
}
