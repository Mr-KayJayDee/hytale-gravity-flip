package com.mythlane.gravityflip.command;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.math.vector.Vector3f;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.arguments.system.RequiredArg;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.mythlane.gravityflip.GravityFlipPlugin;
import com.mythlane.gravityflip.region.GravityFlipRegion;

import javax.annotation.Nonnull;

/** Teleports the calling player to the center of a Gravity Flip region's AABB. */
public final class GravityFlipTpSubCommand extends AbstractPlayerCommand {

    private final GravityFlipPlugin plugin;

    private final RequiredArg<String> nameArg =
            this.withRequiredArg("name", "Name of the target region", ArgTypes.STRING);

    public GravityFlipTpSubCommand(GravityFlipPlugin plugin) {
        super("tp", "Teleport to the center of a Gravity Flip region");
        this.plugin = plugin;
    }

    @Override
    protected void execute(@Nonnull CommandContext ctx,
                           @Nonnull Store<EntityStore> store,
                           @Nonnull Ref<EntityStore> ref,
                           @Nonnull PlayerRef playerRef,
                           @Nonnull World world) {
        String name = nameArg.get(ctx);
        GravityFlipRegion target = null;
        for (GravityFlipRegion r : plugin.regions().all()) {
            if (r.getName().equals(name)) {
                target = r;
                break;
            }
        }
        if (target == null) {
            ctx.sendMessage(Message.raw("[gravityflip] Region '" + name + "' not found."));
            return;
        }

        Vector3d mn = target.getMin();
        Vector3d mx = target.getMax();
        double cx = (mn.x + mx.x) / 2.0;
        double cy = (mn.y + mx.y) / 2.0;
        double cz = (mn.z + mx.z) / 2.0;

        TransformComponent tc = store.getComponent(ref, TransformComponent.getComponentType());
        if (tc == null) {
            ctx.sendMessage(Message.raw(
                    "[gravityflip] TransformComponent missing — teleport impossible."));
            return;
        }
        HeadRotation hr = store.getComponent(ref, HeadRotation.getComponentType());

        // Preserve current orientation: body rotation from Transform, head rotation when available.
        Vector3f bodyRotation = tc.getRotation().clone();
        Teleport teleport = Teleport.createForPlayer(
                new Vector3d(cx, cy, cz), bodyRotation);
        if (hr != null) {
            teleport = teleport.setHeadRotation(hr.getRotation().clone());
        }
        store.addComponent(ref, Teleport.getComponentType(), teleport);

        ctx.sendMessage(Message.raw(String.format(
                "[gravityflip] Teleported to the center of '%s': (%.0f,%.0f,%.0f)",
                name, cx, cy, cz)));
    }
}
