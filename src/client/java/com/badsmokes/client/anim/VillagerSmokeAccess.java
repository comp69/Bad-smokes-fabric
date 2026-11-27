package com.badsmokes.client.anim;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/** Smoking data carried on VillagerRenderState (implemented by a mixin). */
public interface VillagerSmokeAccess {

    /** 0 = not smoking, 1 = cigarette, 2 = cigar. */
    int badsmokes$smoke();
    void badsmokes$setSmoke(int kind);

    /** Draw weight (0..1): head dips, arms lift, ember glows. */
    float badsmokes$draw();
    /** Exhale weight (0..1): chin up, smoke out. */
    float badsmokes$exhale();
    void badsmokes$setCycle(float draw, float exhale);

    /** The lit cigar / cigarette, resolved for rendering. */
    ItemStackRenderState badsmokes$item();
}
