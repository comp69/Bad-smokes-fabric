package com.badsmokes.client.anim;

import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.item.ModItems;
import com.badsmokes.world.ModVillagers;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Smoking villagers (client only, cosmetic).
 *
 * Tobacconists always have a cigar in the corner of the mouth; about one in
 * seven other grown-up villagers (picked by UUID, so always the same ones)
 * smoke cigarettes. Every ~15 s they take a puff: the crossed arms come up
 * to steady it, the head dips into the draw, the ember glows and smokes,
 * then the chin tips up and a cloud comes out. Asleep or as a baby: no.
 *
 * The cycle is a pure function of the world clock and the entity id, so
 * every client sees the same puff at the same moment without any packets.
 */
public final class VillagerSmoking {

    private VillagerSmoking() {}

    private static final int PERIOD = 300;
    private static final int EXHALE_AT = 46;

    private static ItemStack cigar, cigarette;

    /** 0 none, 1 cigarette, 2 cigar. */
    public static int smokes(Villager v) {
        if (!BadSmokesConfig.get().villagersSmoke || v.isBaby() || v.isSleeping()) return 0;
        var prof = v.getVillagerData().profession();
        if (prof.is(ModVillagers.TOBACCONIST)) return 2;
        if (prof.is(VillagerProfession.NONE) || prof.is(VillagerProfession.NITWIT)) return 0;
        return Math.floorMod(v.getUUID().hashCode(), 7) == 0 ? 1 : 0;
    }

    private static float cycle(Entity e, float partial) {
        long t = e.level().getGameTime();
        return Math.floorMod(t + e.getId() * 53L, PERIOD) + partial;
    }

    static float drawAt(float u) {
        return Ease.ramp(u, 0f, 10f) * (1f - Ease.ramp(u, 32f, 42f));
    }

    static float exhaleAt(float u) {
        return Ease.ramp(u, 40f, 48f) * (1f - Ease.ramp(u, 62f, 82f));
    }

    public static void extract(Villager v, VillagerSmokeAccess s, float partial) {
        int kind = smokes(v);
        s.badsmokes$setSmoke(kind);
        if (kind == 0) return;
        float u = cycle(v, partial);
        s.badsmokes$setCycle(drawAt(u), exhaleAt(u));
        if (cigar == null) {
            cigar = new ItemStack(ModItems.LIT_CIGAR);
            cigarette = new ItemStack(ModItems.LIT_CIGARETTE);
        }
        Minecraft.getInstance().getItemModelResolver().updateForLiving(s.badsmokes$item(),
                kind == 2 ? cigar : cigarette, ItemDisplayContext.NONE, v);
    }

    // ── Rendering: the smoke in the corner of the mouth ──────────────────────

    /** Head-model space (pixels, y down, face at z = -4): beside the nose. */
    private static final Vector3f MOUTH = new Vector3f(1.7f, -0.6f, -4.1f);

    static final class Layer extends RenderLayer<VillagerRenderState, VillagerModel> {
        Layer(RenderLayerParent<VillagerRenderState, VillagerModel> parent) {
            super(parent);
        }

        @Override
        public void submit(PoseStack ps, SubmitNodeCollector collector, int light,
                           VillagerRenderState state, float yRot, float xRot) {
            VillagerSmokeAccess s = (VillagerSmokeAccess) (Object) state;
            int kind = s.badsmokes$smoke();
            if (kind == 0 || s.badsmokes$item().isEmpty() || state.isInvisibleToPlayer) return;
            boolean isCigar = kind == 2;
            FpRig.Kind k = isCigar ? FpRig.Kind.CIGAR : FpRig.Kind.CIGARETTE;

            ps.pushPose();
            getParentModel().root().translateAndRotate(ps);
            getParentModel().getHead().translateAndRotate(ps);
            // forward, a bit out to the side and drooping down
            float droop = 0.30f - 0.12f * s.badsmokes$draw();
            Vector3f dir = new Vector3f(0.30f, droop, -1f).normalize();
            Matrix4f rot = FpRig.alignAxes(FpRig.axis(k), new Vector3f(0f, 0f, 1f),
                    dir, new Vector3f(1f, 0f, 0.25f));
            float scale = isCigar ? 0.30f : 0.26f;
            Vector3f head = FpRig.head(k);
            Matrix4f m = new Matrix4f()
                    .translation(MOUTH.x / 16f, MOUTH.y / 16f, MOUTH.z / 16f)
                    .mul(rot).scale(scale)
                    .translate(-head.x + 0.5f, -head.y + 0.5f, -head.z + 0.5f);
            ps.mulPose(m);
            s.badsmokes$item().submit(ps, collector, light, OverlayTexture.NO_OVERLAY, 0);
            ps.popPose();
        }
    }

    // ── Particles ─────────────────────────────────────────────────────────────

    public static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, ctx) -> {
            if (type == net.minecraft.world.entity.EntityTypes.VILLAGER && renderer instanceof VillagerRenderer vr) {
                helper.register(new Layer(vr));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null || mc.isPaused()) return;
            if (!BadSmokesConfig.get().villagersSmoke) return;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!(e instanceof Villager v) || e.distanceToSqr(mc.player) > 32 * 32) continue;
                int kind = smokes(v);
                if (kind == 0) continue;
                tickSmoke(mc, v, kind == 2);
            }
        });
    }

    private static void tickSmoke(Minecraft mc, Villager v, boolean isCigar) {
        int u = (int) cycle(v, 0f);
        float yaw = (float) Math.toRadians(v.getYHeadRot());
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
        Vec3 mouth = v.getEyePosition().add(fwd.scale(0.27)).add(side.scale(-0.11)).add(0, -0.26, 0);
        Vec3 tip = mouth.add(fwd.scale(isCigar ? 0.30 : 0.22)).add(side.scale(-0.08)).add(0, -0.08, 0);
        RandomSource r = v.getRandom();
        if (u == EXHALE_AT) {
            int n = isCigar ? 8 : 5;
            for (int i = 0; i < n; i++) {
                mc.level.addParticle(isCigar ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                        mouth.x, mouth.y + 0.05, mouth.z,
                        fwd.x * 0.05 + (r.nextDouble() - 0.5) * 0.03, 0.02 + r.nextDouble() * 0.02,
                        fwd.z * 0.05 + (r.nextDouble() - 0.5) * 0.03);
            }
        } else if (u > 4 && u < 36 && u % 4 == 0) {
            // the draw: the ember flares and smokes
            mc.level.addParticle(ParticleTypes.SMOKE, tip.x, tip.y, tip.z, 0, 0.02, 0);
            if (r.nextInt(3) == 0) mc.level.addParticle(ParticleTypes.SMALL_FLAME, tip.x, tip.y, tip.z, 0, 0.002, 0);
        } else if (v.tickCount % 18 == 0) {
            mc.level.addParticle(ParticleTypes.SMOKE, tip.x, tip.y + 0.02, tip.z, 0, 0.012, 0);
        }
    }
}
