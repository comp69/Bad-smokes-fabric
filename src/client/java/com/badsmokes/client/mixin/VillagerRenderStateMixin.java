package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.VillagerSmokeAccess;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(VillagerRenderState.class)
public abstract class VillagerRenderStateMixin implements VillagerSmokeAccess {

    @Unique private int badsmokes$smoke;
    @Unique private float badsmokes$draw;
    @Unique private float badsmokes$exhale;
    // created lazily: mixin field initializers are not reliable
    @Unique private ItemStackRenderState badsmokes$item;

    @Override public int badsmokes$smoke() { return badsmokes$smoke; }
    @Override public void badsmokes$setSmoke(int kind) { badsmokes$smoke = kind; }
    @Override public float badsmokes$draw() { return badsmokes$draw; }
    @Override public float badsmokes$exhale() { return badsmokes$exhale; }

    @Override
    public void badsmokes$setCycle(float draw, float exhale) {
        badsmokes$draw = draw;
        badsmokes$exhale = exhale;
    }

    @Override
    public ItemStackRenderState badsmokes$item() {
        if (badsmokes$item == null) badsmokes$item = new ItemStackRenderState();
        return badsmokes$item;
    }
}
