package com.mythlane.gravityflip.wand;

import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.BlockPosition;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.entity.InteractionContext;
import com.hypixel.hytale.server.core.modules.interaction.interaction.CooldownHandler;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.SimpleInstantInteraction;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import javax.annotation.Nonnull;
import java.util.UUID;

/** Wand interaction: Primary click sets pos1, Secondary click sets pos2 in the shared selection store. */
public final class GravityFlipWandInteraction extends SimpleInstantInteraction {

    @Nonnull
    public static final BuilderCodec<GravityFlipWandInteraction> CODEC =
            ((BuilderCodec.Builder) BuilderCodec
                    .builder(GravityFlipWandInteraction.class,
                            GravityFlipWandInteraction::new,
                            SimpleInstantInteraction.CODEC)
                    .documentation(
                            "Gravity Flip wand: Primary click sets pos1, "
                                    + "Secondary click sets pos2, for the clicker's selection."))
                    .build();

    // Volatile: writer (setup thread) must publish safely to reader threads (interaction dispatch).
    private static volatile WandSelectionStore STORE;

    /** Wires the selection store before any click can be processed. */
    public static void bindStore(WandSelectionStore store) {
        STORE = store;
    }

    public GravityFlipWandInteraction() {
    }

    @Override
    protected void firstRun(@Nonnull InteractionType type,
                            @Nonnull InteractionContext context,
                            @Nonnull CooldownHandler cooldownHandler) {
        WandSelectionStore store = STORE;
        if (store == null) {
            return;
        }

        Ref<EntityStore> entityRef = context.getEntity();
        CommandBuffer<EntityStore> commandBuffer = context.getCommandBuffer();
        if (entityRef == null || commandBuffer == null) {
            return;
        }

        PlayerRef playerRef = commandBuffer.getComponent(entityRef, PlayerRef.getComponentType());
        if (playerRef == null) {
            return;
        }

        BlockPosition bp = context.getTargetBlock();
        if (bp == null) {
            playerRef.sendMessage(Message.raw("[gravityflip] No block targeted."));
            return;
        }

        UUID uuid = playerRef.getUuid();
        if (type == InteractionType.Primary) {
            store.setPos1(uuid, bp.x, bp.y, bp.z);
            playerRef.sendMessage(Message.raw(
                    "[gravityflip] pos1 set: (%d, %d, %d)".formatted(bp.x, bp.y, bp.z)));
        } else if (type == InteractionType.Secondary) {
            store.setPos2(uuid, bp.x, bp.y, bp.z);
            playerRef.sendMessage(Message.raw(
                    "[gravityflip] pos2 set: (%d, %d, %d)".formatted(bp.x, bp.y, bp.z)));
        }
    }
}
