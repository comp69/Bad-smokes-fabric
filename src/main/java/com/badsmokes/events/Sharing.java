package com.badsmokes.events;

import com.badsmokes.component.ModComponents;
import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.habit.Habit;
import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.item.IgniterItem;
import com.badsmokes.item.LitSmokeItem;
import com.badsmokes.item.ModItems;
import com.badsmokes.item.PipeItem;
import com.badsmokes.net.ModPackets;
import com.badsmokes.util.ServerTasks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Everything two players do together.
 *
 * PASSING (puff, puff, pass)
 *   Press the Pass key (default H) with a smoke in your hand: you hold it
 *   out. Whoever you were looking at (or anyone close by) right-clicks you
 *   with an EMPTY main hand to take it. A lit one changes hands as it is,
 *   puffs and all. Press the key again, look away or wait 6 s to pull it
 *   back. (Passing used to be sneak + right-click, which stole the click
 *   when you crouched to blow a smoke ring while looking at someone.)
 *
 * LIGHTING SOMEONE
 *   Right-click a player who holds an unlit smoke / packed pipe with your
 *   lit smoke, OR with a lighter / matches. You hold the flame out, they
 *   lean in and take two little draws, and it catches on the draw.
 *   Never while sneaking, so crouch-smoking always just smokes.
 *
 * BLOWING SMOKE AT SOMEONE
 *   Exhale while looking straight at a player a few blocks away: the smoke
 *   (or the ring, if you crouch) goes in their face. Non-smokers cough and
 *   get a few seconds of nausea; smokers just catch a little second-hand
 *   nicotine.
 */
public final class Sharing {

    private Sharing() {}

    // Gesture timing (ticks; must match FpRig)
    private static final int HAND_OUT_TICKS = 120;     // max time you hold it out
    private static final int TAKE_GRAB = 7;            // fingers close on it
    private static final int LIGHT_CATCH = 13;         // LEAN_IN draw lights it
    private static final double REACH = 4.0;

    private record Offer(InteractionHand hand, UUID target, long until, ItemStack snapshot) {}

    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    /** target -> game time they may be blown at again. */
    private static final Map<UUID, Long> BLOWN = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (OFFERS.isEmpty()) return;
            Iterator<Map.Entry<UUID, Offer>> it = OFFERS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Offer> e = it.next();
                ServerPlayer giver = server.getPlayerList().getPlayer(e.getKey());
                Offer o = e.getValue();
                if (giver == null) { it.remove(); continue; }
                boolean stale = giver.level().getGameTime() > o.until()
                        || !stillHolding(giver, o) || giver.isSpectator() || giver.isDeadOrDying();
                if (stale) {
                    it.remove();
                    ModPackets.sendAction(giver, o.hand(), ModPackets.Action.PASS_GIVE, false);
                    giver.sendOverlayMessage(Component.translatable("message.badsmokes.pass.withdrawn")
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        });
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Passing
    // ═══════════════════════════════════════════════════════════════════════

    /** Unlit or lit cigarette / cigar / joint, or a pipe (not mid-puff, not stubbing). */
    public static boolean passable(ItemStack s) {
        if (s.isEmpty()) return false;
        if (s.getOrDefault(ModComponents.STUB_TICKS, 0) > 0) return false;
        if (s.getItem() instanceof LitSmokeItem) return !LitSmokeItem.isSmoking(s);
        if (s.is(ModItems.PIPE)) return !s.getOrDefault(ModComponents.IS_SMOKING, false);
        return ModItems.isUnlitSmoke(s);
    }

    private static boolean stillHolding(ServerPlayer giver, Offer o) {
        ItemStack now = giver.getItemInHand(o.hand());
        return passable(now) && now.getItem() == o.snapshot().getItem();
    }

    /** The Pass key was pressed. */
    public static void onPassKey(ServerPlayer player, int targetId) {
        if (player.isSpectator()) return;
        Offer open = OFFERS.remove(player.getUUID());
        if (open != null) {
            // second press: pull it back
            ModPackets.sendAction(player, open.hand(), ModPackets.Action.PASS_GIVE, false);
            player.sendOverlayMessage(Component.translatable("message.badsmokes.pass.withdrawn")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        InteractionHand hand = passable(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : passable(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        if (hand == null) {
            player.sendOverlayMessage(Component.translatable("message.badsmokes.pass.nothing")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        ItemStack held = player.getItemInHand(hand);

        Player target = null;
        Entity e = targetId >= 0 ? player.level().getEntity(targetId) : null;
        if (e instanceof Player p && p != player && p.distanceTo(player) <= REACH + 1) target = p;

        long until = player.level().getGameTime() + HAND_OUT_TICKS - 6;
        OFFERS.put(player.getUUID(), new Offer(hand, target == null ? null : target.getUUID(), until,
                held.copyWithCount(1)));
        ModPackets.sendAction(player, hand, ModPackets.Action.HAND_OUT, held.getItem() instanceof LitSmokeItem);

        Component what = held.getHoverName();
        player.sendOverlayMessage(target == null
                ? Component.translatable("message.badsmokes.pass.holding", what).withStyle(ChatFormatting.GRAY)
                : Component.translatable("message.badsmokes.pass.holding_to", what, target.getDisplayName())
                        .withStyle(ChatFormatting.GRAY));
        for (ServerPlayer near : player.level().players()) {
            if (near == player || near.distanceTo(player) > REACH + 2) continue;
            if (target != null && near != target) continue;
            near.sendOverlayMessage(Component.translatable("message.badsmokes.pass.offered",
                    player.getDisplayName(), what).withStyle(ChatFormatting.GOLD));
        }
    }

    /**
     * Right-click on a player with an empty main hand. Returns true if it
     * took (or is about to take) something they were passing.
     */
    public static boolean tryTake(Player taker, Player giver) {
        // client: let it through, the server decides (OFFERS is server state)
        if (!(taker instanceof ServerPlayer t) || !(giver instanceof ServerPlayer g)) return false;
        Offer o = OFFERS.get(g.getUUID());
        if (o == null) return false;
        if (o.target() != null && !o.target().equals(t.getUUID())) {
            t.sendOverlayMessage(Component.translatable("message.badsmokes.pass.not_you",
                    g.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return true;
        }
        if (!stillHolding(g, o)) {
            OFFERS.remove(g.getUUID());
            return false;
        }
        OFFERS.remove(g.getUUID());
        ModPackets.sendAction(t, InteractionHand.MAIN_HAND, ModPackets.Action.TAKE, false);
        ModPackets.sendAction(g, o.hand(), ModPackets.Action.PASS_GIVE, true);
        ServerTasks.later(TAKE_GRAB, () -> handOver(g, t, o));
        return true;
    }

    private static void handOver(ServerPlayer giver, ServerPlayer taker, Offer o) {
        if (giver.isRemoved() || taker.isRemoved()) return;
        ItemStack held = giver.getItemInHand(o.hand());
        if (!passable(held) || held.getItem() != o.snapshot().getItem()) return;
        ItemStack one = held.split(1);          // keeps puffs / burn state / cut
        boolean lit = one.getItem() instanceof LitSmokeItem || PipeItem.isLit(one);
        Component name = one.getHoverName();
        if (taker.getMainHandItem().isEmpty()) {
            taker.setItemInHand(InteractionHand.MAIN_HAND, one);
        } else if (!taker.getInventory().add(one)) {
            taker.drop(one, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        giver.level().playSound(null, taker.blockPosition(), SoundEvents.ITEM_PICKUP,
                SoundSource.PLAYERS, 0.35f, 1.3f);
        giver.sendOverlayMessage(Component.translatable("message.badsmokes.share.gave",
                name, taker.getDisplayName()).withStyle(ChatFormatting.GRAY));
        taker.sendOverlayMessage(Component.translatable("message.badsmokes.share.got",
                giver.getDisplayName(), name).withStyle(ChatFormatting.GOLD));
        ModAdvancements.award(giver, lit ? "puff_puff_pass" : "sharing_is_caring");
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Lighting someone else
    // ═══════════════════════════════════════════════════════════════════════

    /** Your lit cigarette, cigar, joint or pipe (not one being stubbed out). */
    public static boolean isLitSource(ItemStack s) {
        if (s.getItem() instanceof LitSmokeItem) return s.getOrDefault(ModComponents.STUB_TICKS, 0) == 0;
        return s.getItem() instanceof PipeItem && PipeItem.isLit(s);
    }

    /** Something that can be lit right now: an unlit (cut) smoke or a packed, unlit pipe. */
    public static boolean lightable(ItemStack s) {
        return ModItems.isLightable(s)
                || (s.getItem() instanceof PipeItem && PipeItem.isPacked(s) && !PipeItem.isLit(s));
    }

    public static InteractionHand unlitHand(Player p) {
        if (lightable(p.getMainHandItem())) return InteractionHand.MAIN_HAND;
        if (lightable(p.getOffhandItem())) return InteractionHand.OFF_HAND;
        return null;
    }

    private static InteractionHand uncutHand(Player p) {
        if (ModItems.needsCut(p.getMainHandItem())) return InteractionHand.MAIN_HAND;
        if (ModItems.needsCut(p.getOffhandItem())) return InteractionHand.OFF_HAND;
        return null;
    }

    /**
     * Right-click on a player with a flame (lit smoke, lighter, matches).
     * Returns false if this click is not a lighting attempt.
     */
    public static boolean tryLight(Player player, Player target, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        boolean igniter = held.getItem() instanceof IgniterItem && hand == InteractionHand.MAIN_HAND;
        if (!igniter && !isLitSource(held)) return false;
        if (com.badsmokes.net.KeyState.alt(player)) return false;

        InteractionHand theirs = unlitHand(target);
        if (theirs == null) {
            // nothing to light: the click falls through (you just puff /
            // flick the lighter), unless their cigar still needs cutting
            if (uncutHand(target) == null) return false;
            if (player instanceof ServerPlayer) {
                player.sendOverlayMessage(Component.translatable("message.badsmokes.share.not_cut",
                        target.getDisplayName()).withStyle(ChatFormatting.GRAY));
            }
            return true;
        }
        if (!(player instanceof ServerPlayer sp) || !(target instanceof ServerPlayer tp)) return true;

        boolean matches = held.is(ModItems.MATCHES);
        boolean cigarLike = target.getItemInHand(theirs).is(ModItems.CIGAR)
                || target.getItemInHand(theirs).is(ModItems.CUBAN_CIGAR);
        if (igniter) {
            if (player.getCooldowns().isOnCooldown(held)) return true;
            player.getCooldowns().addCooldown(held, 30);
            ModPackets.sendAction(sp, hand, ModPackets.Action.LIGHT_FOR, matches);
            sp.level().playSound(null, sp.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS,
                    matches ? 0.6f : 0.7f, matches ? 1.1f : 1.0f);
        } else {
            ModPackets.sendAction(sp, hand, ModPackets.Action.OFFER, false);
        }
        ModPackets.sendAction(tp, theirs, ModPackets.Action.LEAN_IN, cigarLike);

        boolean fizzle = matches && sp.getRandom().nextFloat() < 0.2f;
        if (igniter) {
            if (matches) held.shrink(1);
            else held.hurtAndBreak(cigarLike ? 2 : 1, sp, EquipmentSlot.MAINHAND);
        }
        ServerTasks.later(LIGHT_CATCH, () -> {
            if (sp.isRemoved() || tp.isRemoved()) return;
            if (fizzle) {
                sp.level().playSound(null, tp.blockPosition(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.3f, 1.5f);
                sp.sendOverlayMessage(Component.translatable("message.badsmokes.share.fizzled")
                        .withStyle(ChatFormatting.GRAY));
                return;
            }
            ItemStack stack = tp.getItemInHand(theirs);
            if (!lightable(stack)) return;
            if (stack.getItem() instanceof PipeItem) PipeItem.light(stack);
            else ModItems.lightInHand(tp, theirs);
            ServerLevel level = sp.level();
            Vec3 mid = sp.getEyePosition().add(tp.getEyePosition()).scale(0.5).add(0, -0.2, 0);
            level.sendParticles(ParticleTypes.SMALL_FLAME, mid.x, mid.y, mid.z, 3, 0.04, 0.03, 0.04, 0.005);
            level.sendParticles(ParticleTypes.SMOKE, mid.x, mid.y + 0.05, mid.z, 3, 0.04, 0.03, 0.04, 0.01);
            level.playSound(null, tp.blockPosition(), SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.6f, 1.7f);
            tp.sendOverlayMessage(Component.translatable("message.badsmokes.share.lit_by",
                    sp.getDisplayName()).withStyle(ChatFormatting.GOLD));
            ModAdvancements.award(sp, "got_a_light");
        });
        return true;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Blowing smoke in someone's face
    // ═══════════════════════════════════════════════════════════════════════

    /** Called by SmokingTickHandler on the exhale. */
    public static void onExhale(ServerPlayer smoker, boolean cigar, boolean herb, boolean ring) {
        ServerPlayer target = facing(smoker);
        if (target == null) return;
        long now = smoker.level().getGameTime();
        Long next = BLOWN.get(target.getUUID());
        if (next != null && now < next) return;
        BLOWN.put(target.getUUID(), now + 60);

        boolean smoker2 = Habit.tolerance(target) >= Habit.LIKING;
        if (herb) {
            // contact high
            target.addEffect(new MobEffectInstance(ModEffects.HIGH, 160, 0, false, true, true));
        }
        if (smoker2) {
            if (BadSmokesConfig.get().addiction) Habit.onPuff(target, 0.5f);
            target.sendOverlayMessage(Component.translatable(ring
                            ? "message.badsmokes.blow.ring_smoker" : "message.badsmokes.blow.smoker",
                    smoker.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return;
        }
        // a non-smoker: cough, splutter, wave it away
        ModPackets.sendAction(target, InteractionHand.MAIN_HAND, ModPackets.Action.COUGH, false);
        target.addEffect(new MobEffectInstance(MobEffects.NAUSEA, cigar ? 120 : 80, 0, false, false, true));
        ServerLevel level = target.level();
        for (int i = 0; i < 3; i++) {
            ServerTasks.later(2 + i * 7, () -> {
                if (target.isRemoved()) return;
                level.playSound(null, target.blockPosition(), SoundEvents.PANDA_SNEEZE,
                        SoundSource.PLAYERS, 0.35f, 1.5f + target.getRandom().nextFloat() * 0.3f);
            });
        }
        target.sendOverlayMessage(Component.translatable(ring
                        ? "message.badsmokes.blow.ring_face" : "message.badsmokes.blow.face",
                smoker.getDisplayName()).withStyle(ChatFormatting.RED));
        smoker.sendOverlayMessage(Component.translatable("message.badsmokes.blow.you",
                target.getDisplayName()).withStyle(ChatFormatting.GRAY));
        ModAdvancements.award(smoker, "rude");
    }

    /** The player you are looking right at, within 4 blocks and in sight. */
    private static ServerPlayer facing(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        ServerPlayer best = null;
        double bestDot = 0.94;                         // ~20 degrees
        for (ServerPlayer o : p.level().players()) {
            if (o == p || o.isSpectator()) continue;
            Vec3 to = o.getEyePosition().subtract(eye);
            double d = to.length();
            if (d > REACH || d < 0.3) continue;
            double dot = to.normalize().dot(look);
            if (dot > bestDot && p.hasLineOfSight(o)) {
                bestDot = dot;
                best = o;
            }
        }
        return best;
    }
}
