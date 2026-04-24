package com.mythlane.gravityflip.command;

import com.hypixel.hytale.server.core.command.system.basecommands.AbstractCommandCollection;
import com.mythlane.gravityflip.GravityFlipPlugin;

/**
 * Root command {@code /gravityflip}. Aggregates all Gravity Flip sub-commands.
 *
 * <p>Extends {@link AbstractCommandCollection} — pattern sourced from
 * {@code builtin/teleport/commands/teleport/TeleportCommand} and
 * {@code modules/debug/commands/DebugCommand}. When invoked without a
 * sub-command, the base class emits a usage message listing registered
 * sub-commands (no extra work required here).
 *
 * <p>The plugin reference is stored for future sub-commands (04-03 define,
 * 04-04 list/delete/toggle/tp) that need {@code plugin.wandSelections()} or
 * {@code plugin.configHolder()}.
 */
public final class GravityFlipCommand extends AbstractCommandCollection {

    public GravityFlipCommand(GravityFlipPlugin plugin) {
        super("gravityflip", "Commandes de gestion des zones Gravity Flip");
        this.addSubCommand(new GravityFlipWandSubCommand());
        // 04-03 will addSubCommand(new GravityFlipDefineSubCommand(plugin));
        // 04-04 will addSubCommand(new GravityFlipListSubCommand(plugin));
        //        addSubCommand(new GravityFlipDeleteSubCommand(plugin));
        //        addSubCommand(new GravityFlipToggleSubCommand(plugin));
        //        addSubCommand(new GravityFlipTpSubCommand(plugin));
    }
}
