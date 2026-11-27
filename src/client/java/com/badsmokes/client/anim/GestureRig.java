package com.badsmokes.client.anim;

import com.badsmokes.item.ModItems;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.IdentityHashMap;
import java.util.Map;

/** Minecraft-side glue for {@link FpRig}. */
public final class GestureRig {

    private GestureRig() {}

    public static FpRig.Kind kindOf(ItemStack s) {
        if (s.isEmpty()) return FpRig.Kind.EMPTY;
        if (s.is(ModItems.CIGARETTE) || s.is(ModItems.PREMIUM_CIGARETTE)
                || s.is(ModItems.LIT_CIGARETTE) || s.is(ModItems.LIT_PREMIUM_CIGARETTE)
                || s.is(ModItems.JOINT) || s.is(ModItems.LIT_JOINT)) {
            return FpRig.Kind.CIGARETTE;
        }
        if (s.is(ModItems.CIGAR) || s.is(ModItems.CUBAN_CIGAR)
                || s.is(ModItems.LIT_CIGAR) || s.is(ModItems.LIT_CUBAN_CIGAR)) {
            return FpRig.Kind.CIGAR;
        }
        if (s.is(ModItems.LIGHTER) || s.is(ModItems.GOLD_LIGHTER)) return FpRig.Kind.LIGHTER;
        if (s.is(ModItems.MATCHES)) return FpRig.Kind.MATCHES;
        if (s.is(ModItems.ASHTRAY)) return FpRig.Kind.ASHTRAY;
        if (s.is(ModItems.CIGARETTE_PACK)) return FpRig.Kind.PACK;
        if (s.is(ModItems.CIGAR_CUTTER)) return FpRig.Kind.CUTTER;
        if (s.is(ModItems.GRINDER)) return FpRig.Kind.GRINDER;
        // the pipe is drawn on the holder's geometry (mouthpiece + far end)
        if (s.is(ModItems.CIGARETTE_HOLDER) || s.is(ModItems.PIPE)) return FpRig.Kind.HOLDER;
        return FpRig.Kind.OTHER;
    }

    private static Map<Item, Item> unlit;

    /** The unlit look of a lit smoke (same stack if it has none). */
    public static ItemStack unlitLook(ItemStack s) {
        if (unlit == null) {
            unlit = new IdentityHashMap<>();
            unlit.put(ModItems.LIT_CIGARETTE, ModItems.CIGARETTE);
            unlit.put(ModItems.LIT_PREMIUM_CIGARETTE, ModItems.PREMIUM_CIGARETTE);
            unlit.put(ModItems.LIT_CIGAR, ModItems.CIGAR);
            unlit.put(ModItems.LIT_CUBAN_CIGAR, ModItems.CUBAN_CIGAR);
            unlit.put(ModItems.LIT_JOINT, ModItems.JOINT);
        }
        Item u = unlit.get(s.getItem());
        return u == null ? s : new ItemStack(u, s.getCount());
    }

    /** +1 if this hand is drawn on the right of the screen, -1 on the left. */
    public static int side(Player p, InteractionHand hand) {
        boolean mainRight = p.getMainArm() == HumanoidArm.RIGHT;
        boolean right = hand == InteractionHand.MAIN_HAND ? mainRight : !mainRight;
        return right ? 1 : -1;
    }

    public static InteractionHand actingHand(SmokingAnimState.Data d) {
        return d.actionMainHand ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    public static InteractionHand other(InteractionHand h) {
        return h == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /** Evaluate the current gesture for a player into {@code out}. */
    public static boolean evaluate(Player p, SmokingAnimState.Data d, float pt,
                                   float actEquip, float supEquip, FpRig.Frame out) {
        if (d == null || d.action == SmokingAnimState.Action.NONE || d.action.gesture == null) {
            return false;
        }
        InteractionHand act = actingHand(d);
        InteractionHand sup = other(act);
        FpRig.evaluate(d.action.gesture, SmokingAnimState.actionProgress(d, pt),
                side(p, act), kindOf(p.getItemInHand(act)), kindOf(p.getItemInHand(sup)),
                actEquip, supEquip, d.actionFlag, out);
        return true;
    }

    /**
     * World position that appears at the same spot on screen as a
     * first-person (hand space, fov 70) view-space point. Particles spawned
     * there line up with what the hands are doing.
     */
    public static Vec3 viewToWorld(Vector3f v) {
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        double worldFov = mc.options.fov().get();
        double k = Math.tan(Math.toRadians(worldFov) / 2.0) / Math.tan(Math.toRadians(70.0) / 2.0);
        Vector3f q = new Vector3f((float) (v.x * k), (float) (v.y * k), v.z);
        q.rotate(cam.rotation());
        Vec3 pos = cam.position();
        return new Vec3(pos.x + q.x, pos.y + q.y, pos.z + q.z);
    }

    /** Rough hands-in-front-of-chest point, for other players / third person. */
    public static Vec3 chestPoint(Player p, float pt, double forward, double down) {
        Vec3 eye = p.getEyePosition(pt);
        Vec3 look = p.getViewVector(pt);
        return eye.add(look.scale(forward)).add(0, -down, 0);
    }
}
