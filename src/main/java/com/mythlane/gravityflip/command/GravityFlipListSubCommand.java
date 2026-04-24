package com.mythlane.gravityflip.command;

import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.CommandBase;
import com.mythlane.gravityflip.GravityFlipPlugin;
import com.mythlane.gravityflip.region.GravityFlipRegion;

import javax.annotation.Nonnull;
import java.util.Collection;

/** Lists all persisted Gravity Flip regions. */
public final class GravityFlipListSubCommand extends CommandBase {

    private final GravityFlipPlugin plugin;

    public GravityFlipListSubCommand(GravityFlipPlugin plugin) {
        super("list", "List all Gravity Flip regions");
        this.plugin = plugin;
    }

    @Override
    protected void executeSync(@Nonnull CommandContext ctx) {
        Collection<GravityFlipRegion> all = plugin.regions().all();
        if (all.isEmpty()) {
            ctx.sendMessage(Message.raw("[gravityflip] No regions defined."));
            return;
        }
        ctx.sendMessage(Message.raw("[gravityflip] " + all.size() + " region(s):"));
        for (GravityFlipRegion r : all) {
            Vector3d mn = r.getMin();
            Vector3d mx = r.getMax();
            ctx.sendMessage(Message.raw(String.format(
                    "  - %s : (%.0f,%.0f,%.0f) -> (%.0f,%.0f,%.0f) [%s]",
                    r.getName(), mn.x, mn.y, mn.z, mx.x, mx.y, mx.z,
                    r.isEnabled() ? "enabled" : "disabled")));
        }
    }
}
