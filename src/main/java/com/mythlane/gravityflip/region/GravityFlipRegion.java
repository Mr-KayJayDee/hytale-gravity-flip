package com.mythlane.gravityflip.region;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.validation.Validators;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;

/**
 * A named axis-aligned region in which gravity is inverted for any entity inside.
 *
 * <p>Persisted as part of {@code GravityFlipConfig} via {@link #CODEC}. The region is stored
 * on disk as up to 9 keys :
 * <ul>
 *   <li>{@code Name}           — non-null string identifier</li>
 *   <li>{@code Box}            — non-null AABB (composed of two {@code Vector3d} corners)</li>
 *   <li>{@code Enabled}        — boolean toggle, default {@code true}</li>
 *   <li>{@code FallDamage}     — <b>optional</b> (Plan 03-04). Default {@code false}. When
 *       {@code false}, entities in-region do not suffer fall damage, and post-exit fall
 *       damage is suppressed for {@code GracePeriodMs} ms (see {@code FallDamageSuppressorSystem}).</li>
 *   <li>{@code GracePeriodMs}  — <b>optional</b>, default {@code 2500}. Grace window in ms
 *       after exit during which fall damage remains suppressed.</li>
 *   <li>{@code VerticalForce}  — <b>optional</b>, default {@code 0.1}. Seed added each tick to
 *       NPC {@code forceVelocity.y} to activate the inverted gravity path (Plan 03-03).</li>
 *   <li>{@code AffectPlayers}  — <b>optional</b>, default {@code true}. If {@code false},
 *       players in-region are NOT flipped.</li>
 *   <li>{@code AffectNpcs}     — <b>optional</b>, default {@code true}. If {@code false},
 *       NPCs in-region are NOT flipped / seeded.</li>
 *   <li>{@code AffectItems}    — <b>optional</b>, default {@code true}. If {@code false},
 *       item {@code PhysicsValues.invertedGravity} is NOT mutated.</li>
 *   <li>{@code VisualColor}    — <b>optional</b> (Plan 03-05). Default {@code "#00FFFF"} (cyan).
 *       Hex string {@code #RRGGBB} rendered as debug cube color. Fallback to cyan on invalid hex
 *       (parsing + validation lives in {@code RegionVisualizer}, NOT here).</li>
 *   <li>{@code VisualMode}     — <b>optional</b>, default {@code "Outline"}. One of
 *       {@code "Outline"} / {@code "Faces"} / {@code "Both"} / {@code "None"}. Unknown value
 *       falls back to {@code "Outline"}.</li>
 *   <li>{@code VisualRefreshMs} — <b>optional</b>, default {@code 1000}. Emission period in ms
 *       for the debug shape (refresh cadence ; TTL = refreshMs * 1.2 to avoid flicker).</li>
 *   <li>{@code VisualOpacity}  — <b>optional</b>, default {@code 0.5}. Cube opacity in
 *       {@code [0.0, 1.0]} (clamped in {@code RegionVisualizer}).</li>
 * </ul>
 *
 * <p><b>Back-compat :</b> a legacy {@code regions.json} containing only Name+Box+Enabled
 * continues to load without error — the codec for the 6 new fields does NOT chain
 * {@code addValidator(Validators.nonNull())}, which makes them optional in BuilderField
 * semantics (absence of the BSON key ⇒ setter skipped ⇒ Java default initializer preserved).
 *
 * <p>Note: this build pins {@code com.hypixel.hytale:Server:2026.03.26-89796e57b}, in which
 * {@code Box.min}/{@code Box.max} are {@code com.hypixel.hytale.math.vector.Vector3d}
 * (Hytale's own type — NOT {@code org.joml.Vector3d}, which only appeared in later builds).
 *
 * <p>Fields are package-private mutable so the codec can write into them directly,
 * mirroring the canonical {@code MythLoggerConfig} pattern. Public getters/setters
 * are provided for runtime callers (Phase 4 commands).
 */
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
                    // --- Plan 03-04 : 6 optional tuning fields (no nonNull validator ⇒ optional) ---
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
                    // --- Plan 03-05 : 4 optional visualization fields ---
                    .append(new KeyedCodec<>("VisualColor", Codec.STRING),
                            (r, v) -> r.visualColor = v, r -> r.visualColor).add()
                    .append(new KeyedCodec<>("VisualMode", Codec.STRING),
                            (r, v) -> r.visualMode = v, r -> r.visualMode).add()
                    .append(new KeyedCodec<>("VisualRefreshMs", Codec.INTEGER),
                            (r, v) -> r.visualRefreshMs = v, r -> r.visualRefreshMs).add()
                    .append(new KeyedCodec<>("VisualOpacity", Codec.DOUBLE),
                            (r, v) -> r.visualOpacity = v, r -> r.visualOpacity).add()
                    // --- Plan 03-06 : 2 optional particle-mode fields ---
                    .append(new KeyedCodec<>("VisualParticleId", Codec.STRING),
                            (r, v) -> r.visualParticleId = v, r -> r.visualParticleId).add()
                    .append(new KeyedCodec<>("VisualParticleDensity", Codec.DOUBLE),
                            (r, v) -> r.visualParticleDensity = v, r -> r.visualParticleDensity).add()
                    .build();

    // Package-private mutable fields written directly by the codec setters.
    String name = "";
    Box box = new Box(new Vector3d(), new Vector3d());
    boolean enabled = true;

    // Plan 03-04 : tuning fields — defaults applied when key absent in BSON.
    boolean fallDamage = false;
    int gracePeriodMs = 2500;
    double verticalForce = 0.1;
    boolean affectPlayers = true;
    boolean affectNpcs = true;
    boolean affectItems = true;

    // Plan 03-05 : visualization fields — defaults applied when key absent in BSON.
    String visualColor = "#00FFFF";
    String visualMode = "Outline";
    int visualRefreshMs = 1000;
    double visualOpacity = 0.5;

    // Plan 03-06 : particle-mode fields — default switched to Torch_Fire after UAT
    // showed Dust_Sparkles_Fine is invisible in-world. Torch_Fire is a persistent flame
    // that renders reliably at any altitude. Density 0.3 = ~12 points per 40m edge.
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

    // --- Plan 03-04 getters / setters ---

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

    // --- Plan 03-05 getters / setters ---

    public String getVisualColor() { return visualColor; }
    public String getVisualMode() { return visualMode; }
    public int getVisualRefreshMs() { return visualRefreshMs; }
    public double getVisualOpacity() { return visualOpacity; }

    public void setVisualColor(String v) { this.visualColor = v; }
    public void setVisualMode(String v) { this.visualMode = v; }
    public void setVisualRefreshMs(int v) { this.visualRefreshMs = v; }
    public void setVisualOpacity(double v) { this.visualOpacity = v; }

    // --- Plan 03-06 getters / setters ---

    public String getVisualParticleId() { return visualParticleId; }
    public double getVisualParticleDensity() { return visualParticleDensity; }

    public void setVisualParticleId(String v) { this.visualParticleId = v; }
    public void setVisualParticleDensity(double v) { this.visualParticleDensity = v; }

    /** Convenience accessor for tick-loop / physics consumers in Phase 02-02. */
    public Box asBox() { return box; }
}
