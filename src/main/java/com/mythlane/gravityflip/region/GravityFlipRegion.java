package com.mythlane.gravityflip.region;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.validation.Validators;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;

/** A named axis-aligned region in which gravity is inverted for any entity inside. */
public final class GravityFlipRegion {

    public static final BuilderCodec<GravityFlipRegion> CODEC =
            BuilderCodec.builder(GravityFlipRegion.class, GravityFlipRegion::new)
                    .append(new KeyedCodec<>("Name", Codec.STRING),
                            (r, v) -> r.name = v, r -> r.name)
                            .addValidator(Validators.nonNull()).add()
                    .append(new KeyedCodec<>("Box", Box.CODEC),
                            (r, v) -> r.box = v, r -> r.box)
                            .addValidator(Validators.nonNull()).add()
                    .append(new KeyedCodec<>("Enabled", Codec.BOOLEAN),
                            (r, v) -> r.enabled = v, r -> r.enabled).add()
                    // Optional tuning fields (no nonNull validator => absence preserves Java defaults).
                    .append(new KeyedCodec<>("FallDamage", Codec.BOOLEAN),
                            (r, v) -> r.fallDamage = v, r -> r.fallDamage).add()
                    .append(new KeyedCodec<>("GracePeriodMs", Codec.INTEGER),
                            (r, v) -> r.gracePeriodMs = v, r -> r.gracePeriodMs).add()
                    .append(new KeyedCodec<>("VerticalForce", Codec.DOUBLE),
                            (r, v) -> r.verticalForce = v, r -> r.verticalForce).add()
                    .append(new KeyedCodec<>("AffectPlayers", Codec.BOOLEAN),
                            (r, v) -> r.affectPlayers = v, r -> r.affectPlayers).add()
                    .append(new KeyedCodec<>("AffectNpcs", Codec.BOOLEAN),
                            (r, v) -> r.affectNpcs = v, r -> r.affectNpcs).add()
                    .append(new KeyedCodec<>("AffectItems", Codec.BOOLEAN),
                            (r, v) -> r.affectItems = v, r -> r.affectItems).add()
                    .append(new KeyedCodec<>("VisualColor", Codec.STRING),
                            (r, v) -> r.visualColor = v, r -> r.visualColor).add()
                    .append(new KeyedCodec<>("VisualMode", Codec.STRING),
                            (r, v) -> r.visualMode = v, r -> r.visualMode).add()
                    .append(new KeyedCodec<>("VisualRefreshMs", Codec.INTEGER),
                            (r, v) -> r.visualRefreshMs = v, r -> r.visualRefreshMs).add()
                    .append(new KeyedCodec<>("VisualOpacity", Codec.DOUBLE),
                            (r, v) -> r.visualOpacity = v, r -> r.visualOpacity).add()
                    .append(new KeyedCodec<>("VisualParticleId", Codec.STRING),
                            (r, v) -> r.visualParticleId = v, r -> r.visualParticleId).add()
                    .append(new KeyedCodec<>("VisualParticleDensity", Codec.DOUBLE),
                            (r, v) -> r.visualParticleDensity = v, r -> r.visualParticleDensity).add()
                    .build();

    // Package-private mutable fields written directly by the codec setters.
    String name = "";
    Box box = new Box(new Vector3d(), new Vector3d());
    boolean enabled = true;

    boolean fallDamage = false;
    int gracePeriodMs = 2500;
    double verticalForce = 0.1;
    boolean affectPlayers = true;
    boolean affectNpcs = true;
    boolean affectItems = true;

    String visualColor = "#00FFFF";
    String visualMode = "Outline";
    int visualRefreshMs = 1000;
    double visualOpacity = 0.5;

    // Torch_Fire chosen because Dust_Sparkles_Fine is effectively invisible in-world.
    String visualParticleId = "Torch_Fire";
    double visualParticleDensity = 0.3;

    public GravityFlipRegion() {}

    public GravityFlipRegion(String name, Box box, boolean enabled) {
        this.name = name;
        this.box = box;
        this.enabled = enabled;
    }

    public String getName() { return name; }
    public Box getBox() { return box; }
    public Vector3d getMin() { return box.min; }
    public Vector3d getMax() { return box.max; }
    public boolean isEnabled() { return enabled; }

    public void setName(String n) { this.name = n; }
    public void setBox(Box b) { this.box = b; }
    public void setEnabled(boolean v) { this.enabled = v; }

    public boolean isFallDamage() { return fallDamage; }
    public int getGracePeriodMs() { return gracePeriodMs; }
    public double getVerticalForce() { return verticalForce; }
    public boolean isAffectPlayers() { return affectPlayers; }
    public boolean isAffectNpcs() { return affectNpcs; }
    public boolean isAffectItems() { return affectItems; }

    public void setFallDamage(boolean v) { this.fallDamage = v; }
    public void setGracePeriodMs(int v) { this.gracePeriodMs = v; }
    public void setVerticalForce(double v) { this.verticalForce = v; }
    public void setAffectPlayers(boolean v) { this.affectPlayers = v; }
    public void setAffectNpcs(boolean v) { this.affectNpcs = v; }
    public void setAffectItems(boolean v) { this.affectItems = v; }

    public String getVisualColor() { return visualColor; }
    public String getVisualMode() { return visualMode; }
    public int getVisualRefreshMs() { return visualRefreshMs; }
    public double getVisualOpacity() { return visualOpacity; }

    public void setVisualColor(String v) { this.visualColor = v; }
    public void setVisualMode(String v) { this.visualMode = v; }
    public void setVisualRefreshMs(int v) { this.visualRefreshMs = v; }
    public void setVisualOpacity(double v) { this.visualOpacity = v; }

    public String getVisualParticleId() { return visualParticleId; }
    public double getVisualParticleDensity() { return visualParticleDensity; }

    public void setVisualParticleId(String v) { this.visualParticleId = v; }
    public void setVisualParticleDensity(double v) { this.visualParticleDensity = v; }

    /** Convenience accessor for tick-loop / physics consumers. */
    public Box asBox() { return box; }
}
