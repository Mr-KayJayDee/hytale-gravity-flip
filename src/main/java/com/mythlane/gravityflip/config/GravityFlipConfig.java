package com.mythlane.gravityflip.config;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.array.ArrayCodec;
import com.mythlane.gravityflip.region.GravityFlipRegion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Root config wrapping the persisted list of {@link GravityFlipRegion}s (persisted as regions.json). */
public final class GravityFlipConfig {

    public static final BuilderCodec<GravityFlipConfig> CODEC =
            BuilderCodec.builder(GravityFlipConfig.class, GravityFlipConfig::new)
                    .append(
                            new KeyedCodec<>("Regions",
                                    new ArrayCodec<>(GravityFlipRegion.CODEC, GravityFlipRegion[]::new)),
                            // Decode into a MUTABLE ArrayList so commands can add/remove at runtime.
                            (c, arr) -> c.regions = new ArrayList<>(Arrays.asList(arr)),
                            c -> c.regions.toArray(GravityFlipRegion[]::new)
                    ).add()
                    .build();

    private List<GravityFlipRegion> regions = new ArrayList<>();

    public GravityFlipConfig() {}

    public List<GravityFlipRegion> getRegions() {
        return regions;
    }

    public void setRegions(List<GravityFlipRegion> r) {
        this.regions = (r == null) ? new ArrayList<>() : r;
    }
}
