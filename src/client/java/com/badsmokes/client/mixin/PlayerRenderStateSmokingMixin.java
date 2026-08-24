package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.SmokingRenderStateAccess;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.UUID;

/**
 * Attaches the acting player's UUID plus all smoking display data onto
 * AvatarRenderState (aka the old PlayerRenderState) so the model mixin and
 * the third-person mouth item mixin know which animation data to apply.
 */
@Mixin(AvatarRenderState.class)
public abstract class PlayerRenderStateSmokingMixin implements SmokingRenderStateAccess {

    @Unique
    private UUID badsmokes$playerUuid;

    @Unique
    private ItemStack badsmokes$mouthStack = ItemStack.EMPTY;

    @Unique
    private boolean badsmokes$mouthCigar;

    @Unique
    private boolean badsmokes$hideRightHand;

    @Unique
    private boolean badsmokes$hideLeftHand;

    @Unique
    private float badsmokes$eyeHeight = 1.62f;

    @Unique
    private float badsmokes$headYaw;

    @Unique
    private float badsmokes$bodyYaw;

    @Unique
    private float badsmokes$pitch;

    @Override
    public void badsmokes$setPlayerUuid(UUID id) {
        this.badsmokes$playerUuid = id;
    }

    @Override
    public UUID badsmokes$getPlayerUuid() {
        return this.badsmokes$playerUuid;
    }

    @Override
    public void badsmokes$setMouthStack(ItemStack stack) {
        this.badsmokes$mouthStack = stack;
    }

    @Override
    public ItemStack badsmokes$getMouthStack() {
        return this.badsmokes$mouthStack;
    }

    @Override
    public void badsmokes$setMouthCigar(boolean cigar) {
        this.badsmokes$mouthCigar = cigar;
    }

    @Override
    public boolean badsmokes$isMouthCigar() {
        return this.badsmokes$mouthCigar;
    }

    @Override
    public void badsmokes$setHideHands(boolean hideRight, boolean hideLeft) {
        this.badsmokes$hideRightHand = hideRight;
        this.badsmokes$hideLeftHand = hideLeft;
    }

    @Override
    public boolean badsmokes$hideRightHand() {
        return this.badsmokes$hideRightHand;
    }

    @Override
    public boolean badsmokes$hideLeftHand() {
        return this.badsmokes$hideLeftHand;
    }

    @Override
    public void badsmokes$setRotations(float headYaw, float bodyYaw, float pitch) {
        this.badsmokes$headYaw = headYaw;
        this.badsmokes$bodyYaw = bodyYaw;
        this.badsmokes$pitch = pitch;
    }

    @Override
    public float badsmokes$getHeadYaw() {
        return this.badsmokes$headYaw;
    }

    @Override
    public float badsmokes$getBodyYaw() {
        return this.badsmokes$bodyYaw;
    }

    @Override
    public float badsmokes$getPitch() {
        return this.badsmokes$pitch;
    }

    @Override
    public void badsmokes$setEyeHeight(float eyeHeight) {
        this.badsmokes$eyeHeight = eyeHeight;
    }

    @Override
    public float badsmokes$getEyeHeight() {
        return this.badsmokes$eyeHeight;
    }
}
