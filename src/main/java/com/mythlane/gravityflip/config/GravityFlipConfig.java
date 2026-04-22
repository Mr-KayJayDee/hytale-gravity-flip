package com.mythlane.gravityflip.config;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.array.ArrayCodec;
import com.mythlane.gravityflip.region.GravityFlipRegion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Root config wrapping the persisted list of {@link GravityFlipRegion}s.
 *
 * <p>Persisted as {@code <dataDirectory>/regions.json} via the named
 * {@code withConfig("regions", GravityFlipConfig.CODEC)} overload on
 * {@code PluginBase}. The 1-arg overload would hardcode {@code config.json} —
 * deliberately avoided.
 *
 * <p>The decoded list is wrapped in a <em>mutable</em> {@code ArrayList}
 * (NOT {@code List.of(arr)}, which is immutable) so Phase 4 command handlers
 * can {@code add}/{@code remove} regions at runtime. Callers that mutate the
 * list MUST call {@code Config.save()} afterwards — there is no auto-save
 * lifecycle hook.
 */
public final class GravityFlipConfig {

    public static final BuilderCodec<GravityFlipConfig> CODEC =
            BuilderCodec.builder(GravityFlipConfig.class, GravityFlipConfig::new)
                    .append(
                            new KeyedCodec<>("Regions",
                                    new ArrayCodec<>(GravityFlipRegion.CODEC, GravityFlipRegion[]::new)),
                            // Decode setter: wrap in a MUTABLE ArrayList so commands can add/remove.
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
