package com.mythlane.gravityflip.command;

import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.CommandBase;
import com.mythlane.gravityflip.GravityFlipPlugin;
import com.mythlane.gravityflip.region.GravityFlipRegion;

import javax.annotation.Nonnull;
import java.util.Collection;

/**
 * {@code /gravityflip list} — liste toutes les régions Gravity Flip persistées.
 *
 * <p>Étend {@link CommandBase} (et non {@code AbstractPlayerCommand}) pour
 * fonctionner aussi depuis la console serveur : cette commande est admin-only
 * de par sa permission auto-générée ({@code mythlane.gravityflip.command.gravityflip.list}),
 * mais n'a pas besoin d'un {@code PlayerRef} — seulement de {@code ctx.sendMessage(...)}.
 *
 * <p>Format de sortie (une ligne par région) :
 * <pre>
 *   - test-zone-1 : (10,64,10) → (21,71,21) [enabled]
 * </pre>
 *
 * <p>Threat surface : T-04-04-01 (Information Disclosure) accepté — les coords
 * des régions sont visibles pour tout opérateur avec la permission list ; c'est
 * la spec attendue pour un outil builder.
 */
public final class GravityFlipListSubCommand extends CommandBase {

    private final GravityFlipPlugin plugin;

    public GravityFlipListSubCommand(GravityFlipPlugin plugin) {
        super("list", "Liste toutes les régions Gravity Flip");
        this.plugin = plugin;
    }

    @Override
    protected void executeSync(@Nonnull CommandContext ctx) {
        Collection<GravityFlipRegion> all = plugin.regions().all();
        if (all.isEmpty()) {
            ctx.sendMessage(Message.raw("[gravityflip] Aucune région définie."));
            return;
        }
        ctx.sendMessage(Message.raw("[gravityflip] " + all.size() + " région(s) :"));
        for (GravityFlipRegion r : all) {
            Vector3d mn = r.getMin();
            Vector3d mx = r.getMax();
            ctx.sendMessage(Message.raw(String.format(
                    "  - %s : (%.0f,%.0f,%.0f) → (%.0f,%.0f,%.0f) [%s]",
                    r.getName(), mn.x, mn.y, mn.z, mx.x, mx.y, mx.z,
                    r.isEnabled() ? "enabled" : "disabled")));
        }
    }
}
