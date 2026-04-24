package com.mythlane.gravityflip.command;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackTransaction;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;

/** {@code /gravityflip wand} — gives a Gravity Flip Wand to the calling player. */
public final class GravityFlipWandSubCommand extends AbstractPlayerCommand {

    private static final String WAND_ITEM_ID = "gravityflip_wand";

    public GravityFlipWandSubCommand() {
        super("wand", "Get a Gravity Flip Wand");
    }

    @Override
    protected void execute(@Nonnull CommandContext context,
                           @Nonnull Store<EntityStore> store,
                           @Nonnull Ref<EntityStore> ref,
                           @Nonnull PlayerRef playerRef,
                           @Nonnull World world) {
        Item item = Item.getAssetMap().getAsset(WAND_ITEM_ID);
        if (item == null) {
            context.sendMessage(Message.raw(
                    "[gravityflip] Item '" + WAND_ITEM_ID
                            + "' not found — asset not loaded?"));
            return;
        }
        Player playerComponent = store.getComponent(ref, Player.getComponentType());
        if (playerComponent == null) {
            context.sendMessage(Message.raw("[gravityflip] Player component missing."));
            return;
        }
        ItemStack stack = new ItemStack(item.getId(), 1, null);
        ItemStackTransaction transaction = playerComponent.giveItem(stack, ref, store);
        ItemStack remainder = transaction.getRemainder();
        if (remainder == null || remainder.isEmpty()) {
            context.sendMessage(Message.raw("[gravityflip] Wand added to your inventory."));
        } else {
            context.sendMessage(Message.raw(
                    "[gravityflip] Inventory full — cannot add the wand."));
        }
    }
}
