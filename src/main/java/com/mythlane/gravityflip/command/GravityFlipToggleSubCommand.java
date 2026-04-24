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

/** Enables/disables a Gravity Flip region and persists the change. */
public final class GravityFlipToggleSubCommand extends CommandBase {

    private final GravityFlipPlugin plugin;

    private final RequiredArg<String> nameArg =
            this.withRequiredArg("name", "Name of the region to toggle", ArgTypes.STRING);

    public GravityFlipToggleSubCommand(GravityFlipPlugin plugin) {
        super("toggle", "Enable/disable a Gravity Flip region");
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
            ctx.sendMessage(Message.raw("[gravityflip] Region '" + name + "' not found."));
            return;
        }
        boolean next = !found.isEnabled();
        if (!plugin.regions().setEnabled(name, next)) {
            // Rare race: region removed between all() and setEnabled().
            ctx.sendMessage(Message.raw("[gravityflip] Region '" + name + "' not found."));
            return;
        }
        try {
            plugin.configHolder().save().join();
        } catch (Throwable th) {
            plugin.getLogger().at(Level.WARNING).withCause(th)
                    .log("[toggle] save failed for region '" + name + "'");
            ctx.sendMessage(Message.raw(
                    "[gravityflip] Toggled in memory, but persistence failed — see logs."));
            return;
        }
        ctx.sendMessage(Message.raw(
                "[gravityflip] Region '" + name + "' " + (next ? "enabled" : "disabled") + "."));
    }
}
