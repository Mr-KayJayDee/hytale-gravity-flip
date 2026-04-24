package com.mythlane.gravityflip.command;

import com.hypixel.hytale.server.core.command.system.basecommands.AbstractCommandCollection;
import com.mythlane.gravityflip.GravityFlipPlugin;

/** Root command {@code /gravityflip} — aggregates all sub-commands. */
public final class GravityFlipCommand extends AbstractCommandCollection {

    public GravityFlipCommand(GravityFlipPlugin plugin) {
        super("gravityflip", "Gravity Flip region management commands");
        this.addSubCommand(new GravityFlipWandSubCommand());
        this.addSubCommand(new GravityFlipDefineSubCommand(plugin));
        this.addSubCommand(new GravityFlipListSubCommand(plugin));
        this.addSubCommand(new GravityFlipDeleteSubCommand(plugin));
        this.addSubCommand(new GravityFlipToggleSubCommand(plugin));
        this.addSubCommand(new GravityFlipTpSubCommand(plugin));
    }
}
