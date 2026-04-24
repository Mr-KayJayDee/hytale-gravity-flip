package com.mythlane.gravityflip.command;

import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.arguments.system.RequiredArg;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import com.hypixel.hytale.server.core.command.system.basecommands.CommandBase;
import com.mythlane.gravityflip.GravityFlipPlugin;
import com.mythlane.gravityflip.region.GravityFlipRegion;

import javax.annotation.Nonnull;
import java.util.logging.Level;

/**
 * {@code /gravityflip toggle <name>} — flippe le flag {@code enabled} d'une région
 * sans toucher aux corners ni aux autres champs.
 *
 * <p>Étend {@link CommandBase} (utilisable console + joueur).
 *
 * <p>Flow : lookup région → lecture {@code isEnabled()} → {@code registry.setEnabled(name, !current)}
 * → {@code configHolder.save().join()} → message avec le nouvel état.
 *
 * <p>Race (T-04-04-04) : lookup + setEnabled non atomique entre eux. Deux toggles
 * simultanés sur le même nom produisent un état final indéterminé mais cohérent
 * sur disque ({@code RegionRegistry.setEnabled} est synchronisé sur {@code mutationLock}).
 * Acceptable v1 (single-operator builder).
 */
public final class GravityFlipToggleSubCommand extends CommandBase {

    private final GravityFlipPlugin plugin;

    private final RequiredArg<String> nameArg =
            this.withRequiredArg("name", "Nom de la région à toggler", ArgTypes.STRING);

    public GravityFlipToggleSubCommand(GravityFlipPlugin plugin) {
        super("toggle", "Active/désactive une région Gravity Flip");
        this.plugin = plugin;
    }

    @Override
    protected void executeSync(@Nonnull CommandContext ctx) {
        String name = nameArg.get(ctx);
        GravityFlipRegion found = null;
        for (GravityFlipRegion r : plugin.regions().all()) {
            if (r.getName().equals(name)) {
                found = r;
                break;
            }
        }
        if (found == null) {
            ctx.sendMessage(Message.raw("[gravityflip] Région '" + name + "' introuvable."));
            return;
        }
        boolean next = !found.isEnabled();
        if (!plugin.regions().setEnabled(name, next)) {
            // Course ultra-rare : région supprimée entre all() et setEnabled().
            ctx.sendMessage(Message.raw("[gravityflip] Région '" + name + "' introuvable."));
            return;
        }
        try {
            plugin.configHolder().save().join();
        } catch (Throwable th) {
            plugin.getLogger().at(Level.WARNING).withCause(th)
                    .log("[toggle] save failed for region '" + name + "'");
            ctx.sendMessage(Message.raw(
                    "[gravityflip] Toggle en mémoire OK, persistance échouée — voir logs."));
            return;
        }
        ctx.sendMessage(Message.raw(
                "[gravityflip] Région '" + name + "' " + (next ? "activée" : "désactivée") + "."));
    }
}
