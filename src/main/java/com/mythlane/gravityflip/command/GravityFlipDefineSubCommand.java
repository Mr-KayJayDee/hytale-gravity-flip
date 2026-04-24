package com.mythlane.gravityflip.command;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.arguments.system.RequiredArg;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.mythlane.gravityflip.GravityFlipPlugin;
import com.mythlane.gravityflip.region.GravityFlipRegion;
import com.mythlane.gravityflip.wand.WandSelectionStore;

import javax.annotation.Nonnull;
import java.util.UUID;
import java.util.logging.Level;

/** Creates and persists a new region from the caller's wand selection. */
public final class GravityFlipDefineSubCommand extends AbstractPlayerCommand {

    private final GravityFlipPlugin plugin;

    private final RequiredArg<String> nameArg =
            this.withRequiredArg("name", "Region name (a-z0-9_-, 1-32 chars)", ArgTypes.STRING);

    public GravityFlipDefineSubCommand(GravityFlipPlugin plugin) {
        super("define", "Create a Gravity Flip region from the wand selection");
        this.plugin = plugin;
    }

    @Override
    protected void execute(@Nonnull CommandContext ctx,
                           @Nonnull Store<EntityStore> store,
                           @Nonnull Ref<EntityStore> ref,
                           @Nonnull PlayerRef playerRef,
                           @Nonnull World world) {
        String name = nameArg.get(ctx);
        if (!DefineValidation.isValidName(name)) {
            ctx.sendMessage(Message.raw(
                    "[gravityflip] Invalid name — expected [a-zA-Z0-9_-]{1,32}."));
            return;
        }

        UUID uuid = playerRef.getUuid();
        WandSelectionStore.Selection sel = plugin.wandSelections().get(uuid);
        if (sel.pos1 == null || sel.pos2 == null) {
            ctx.sendMessage(Message.raw(
                    "[gravityflip] Incomplete selection — left-click then right-click a block with the wand before define."));
            return;
        }

        int[] mn = DefineValidation.componentwiseMin(sel.pos1, sel.pos2);
        int[] mx = DefineValidation.componentwiseMax(sel.pos1, sel.pos2);
        // Inflate max by +1 per axis so the max block is INSIDE the AABB (blocks occupy the unit cube [x,x+1]).
        Box box = new Box(
                new Vector3d(mn[0], mn[1], mn[2]),
                new Vector3d(mx[0] + 1.0, mx[1] + 1.0, mx[2] + 1.0));
        GravityFlipRegion region = new GravityFlipRegion(name, box, true);

        try {
            plugin.regions().add(region);
        } catch (IllegalArgumentException ex) {
            ctx.sendMessage(Message.raw(
                    "[gravityflip] A region named '" + name + "' already exists."));
            return;
        }

        try {
            plugin.configHolder().save().join();
        } catch (Throwable th) {
            plugin.getLogger().at(Level.WARNING).withCause(th)
                    .log("[define] save failed for region '" + name + "'");
            ctx.sendMessage(Message.raw(
                    "[gravityflip] Region created (in memory) but persistence failed — see logs."));
            return;
        }

        plugin.wandSelections().clear(uuid);
        ctx.sendMessage(Message.raw(
                "[gravityflip] Region '" + name + "' created: "
                        + "(" + mn[0] + "," + mn[1] + "," + mn[2] + ") -> "
                        + "(" + (mx[0] + 1) + "," + (mx[1] + 1) + "," + (mx[2] + 1) + ")"));
    }
}
