package com.badsmokes.tutorial;

import net.minecraft.world.entity.player.Player;

/**
 * Accessor interface implemented by the Player mixin.
 * Lives OUTSIDE the mixin package — everything under com.badsmokes.mixin
 * must be an actual Mixin class.
 *
 * Holds the guide progress bitmask and the smoking habit (tolerance + the
 * game time of the last puff), all saved with the player.
 */
public interface PlayerProgressAccess {

    long badsmokes$getProgress();
    void badsmokes$setProgress(long bits);

    float badsmokes$getTolerance();
    void badsmokes$setTolerance(float tolerance);

    long badsmokes$getLastSmoke();
    void badsmokes$setLastSmoke(long gameTime);

    static PlayerProgressAccess of(Player player) {
        return (PlayerProgressAccess) player;
    }
}
