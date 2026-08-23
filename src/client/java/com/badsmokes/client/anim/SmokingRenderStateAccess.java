package com.badsmokes.client.anim;

import java.util.UUID;

/**
 * Accessor interface implemented by the AvatarRenderState mixin.
 * Lives in the anim package — everything under com.badsmokes.client.mixin
 * must be an actual Mixin class.
 */
public interface SmokingRenderStateAccess {
    void badsmokes$setPlayerUuid(UUID id);
    UUID badsmokes$getPlayerUuid();
}
