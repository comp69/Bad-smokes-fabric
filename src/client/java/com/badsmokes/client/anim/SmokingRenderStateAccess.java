package com.badsmokes.client.anim;

import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * Accessor interface implemented by the AvatarRenderState mixin.
 * Lives in the anim package — everything under com.badsmokes.client.mixin
 * must be an actual Mixin class.
 *
 * Extended during the 1.16.5 parity port so the render state can also carry
 * everything the third-person mouth-item renderer (SmokingThirdPersonRenderer
 * equivalent) needs: the display stack, cigar flag, per-hand hide flags and
 * the interpolated head/body rotations the 1.16.5 math works from.
 */
public interface SmokingRenderStateAccess {

    void badsmokes$setPlayerUuid(UUID id);
    UUID badsmokes$getPlayerUuid();

    /** Copy of the lit stack that is travelling to the mouth (EMPTY if none). */
    void badsmokes$setMouthStack(ItemStack stack);
    ItemStack badsmokes$getMouthStack();

    /** True when the mouth stack belongs to a cigar. */
    void badsmokes$setMouthCigar(boolean cigar);
    boolean badsmokes$isMouthCigar();

    /** Hide the in-fist vanilla render for the right / left hand. */
    void badsmokes$setHideHands(boolean hideRight, boolean hideLeft);
    boolean badsmokes$hideRightHand();
    boolean badsmokes$hideLeftHand();

    /** Interpolated rotations captured at extractRenderState time so the
     *  mouth-item math is identical to 1.16.5's RenderPlayerEvent.Post. */
    void badsmokes$setRotations(float headYaw, float bodyYaw, float pitch);
    float badsmokes$getHeadYaw();
    float badsmokes$getBodyYaw();
    float badsmokes$getPitch();

    /** Live eye height (== player.getEyeHeight() in the 1.16.5 renderer). */
    void badsmokes$setEyeHeight(float eyeHeight);
    float badsmokes$getEyeHeight();
}
