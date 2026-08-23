package com.badsmokes.tutorial;

import net.minecraft.world.entity.player.Player;

/**
 * Accessor interface implemented by the Player mixin.
 * Lives OUTSIDE the mixin package — everything under com.badsmokes.mixin
 * must be an actual Mixin class.
 */
public interface PlayerProgressAccess {

    long badsmokes$getProgress();
    void badsmokes$setProgress(long bits);

    static PlayerProgressAccess of(Player player) {
        return (PlayerProgressAccess) player;
    }
}
