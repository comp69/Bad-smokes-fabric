package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.SmokingRenderStateAccess;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.UUID;

/**
 * Attaches the acting player's UUID onto AvatarRenderState (aka the old
 * PlayerRenderState) so the model mixin knows which animation pose to apply.
 */
@Mixin(AvatarRenderState.class)
public abstract class PlayerRenderStateSmokingMixin implements SmokingRenderStateAccess {

    @Unique
    private UUID badsmokes$playerUuid;

    @Override
    public void badsmokes$setPlayerUuid(UUID id) {
        this.badsmokes$playerUuid = id;
    }

    @Override
    public UUID badsmokes$getPlayerUuid() {
        return this.badsmokes$playerUuid;
    }
}
