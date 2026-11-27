package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.habit.Habit;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Base class for every lit smokable. All puff logic lives here; the concrete
 * variants (cigarette / premium / cigar / cuban) just provide different values.
 *
 * 1.16.5 parity details in this file:
 *   - vanilla item cooldowns drive re-puffing (1.16.5 checked
 *     player.getCooldowns().isOnCooldown(this) and added the same cooldown
 *     after each puff — you see the cooldown sweep on the item)
 *   - the stack glows (1.16.5 isFoil) while the smoking window is open;
 *     SmokingTickHandler removes the glow when it ends
 *   - per-type visual puff scale for the mouth renderer:
 *       cigarette: 0.30 + 0.70 * puffsLeft / maxPuffs
 *       cigar:     0.35 + 0.65 * puffsLeft / maxPuffs
 */
public class LitSmokeItem extends Item {

    private final boolean cigar;
    private final int maxPuffs;
    private final int smokeDuration;
    private final int puffCooldown;
    /** A joint: gets you high instead of feeding the nicotine habit. */
    private final boolean herb;

    public LitSmokeItem(Properties properties, boolean cigar, int maxPuffs,
                        int smokeDuration, int puffCooldown) {
        this(properties, cigar, maxPuffs, smokeDuration, puffCooldown, false);
    }

    public LitSmokeItem(Properties properties, boolean cigar, int maxPuffs,
                        int smokeDuration, int puffCooldown, boolean herb) {
        super(properties);
        this.cigar = cigar;
        this.maxPuffs = maxPuffs;
        this.smokeDuration = smokeDuration;
        this.puffCooldown = puffCooldown;
        this.herb = herb;
    }

    public boolean isCigar() { return cigar; }
    public boolean isHerb() { return herb; }
    public int maxPuffs() { return maxPuffs; }
    public int smokeDuration() { return smokeDuration; }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // Frozen while being stubbed out / re-puffing too fast (1.16.5 used
        // the vanilla cooldown system: same check, same sweep on the icon)
        if (stack.getOrDefault(ModComponents.STUB_TICKS, 0) > 0) {
            return InteractionResult.FAIL;
        }
        if (player.getCooldowns().isOnCooldown(stack)) {
            return InteractionResult.FAIL;
        }

        int puffsLeft = getPuffs(stack);
        if (puffsLeft <= 0) return InteractionResult.FAIL;

        if (!level.isClientSide()) {
            ServerLevel server = (ServerLevel) level;

            puffsLeft--;
            stack.set(ModComponents.PUFFS_LEFT, puffsLeft);
            stack.set(ModComponents.IS_SMOKING, true);
            stack.set(ModComponents.SMOKE_TICKS, smokeDuration);

            // 1.16.5 isFoil: lit item glints while the smoking window is open
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);

            // 1.16.5: vanilla cooldown between puffs (visual sweep + gate)
            player.getCooldowns().addCooldown(stack, puffCooldown);

            // Burn the item model down: stage = how many puffs are gone.
            int stage = Math.max(0, Math.min(3, maxPuffs - puffsLeft));
            stack.set(DataComponents.CUSTOM_MODEL_DATA,
                    new net.minecraft.world.item.component.CustomModelData(
                            java.util.List.of((float) stage),
                            java.util.List.of(),
                            java.util.List.of(),
                            java.util.List.of()));

            // Inhale sound
            level.playSound(null, player.blockPosition(), SoundEvents.FIRE_AMBIENT,
                    SoundSource.PLAYERS, 0.45f, cigar ? 1.3f : 1.9f);

            // Small inhale particles
            Vec3 look = player.getLookAngle();
            Vec3 mouth = player.getEyePosition(1.0f).add(look.scale(0.5));
            server.sendParticles(ParticleTypes.SMOKE, mouth.x, mouth.y - 0.05, mouth.z,
                    cigar ? 6 : 3, 0.08, 0.03, 0.08, 0.005);

            int totalPuffs = maxPuffs - puffsLeft;
            if (herb) {
                // Joint: the high builds with every puff (II after 3, III after 5)
                int amp = totalPuffs >= 5 ? 2 : totalPuffs >= 3 ? 1 : 0;
                MobEffectInstance cur = player.getEffect(ModEffects.HIGH);
                int dur = 900 + totalPuffs * 240 + (cur == null ? 0 : Math.min(1200, cur.getDuration() / 2));
                player.addEffect(new MobEffectInstance(ModEffects.HIGH,
                        Math.round(dur * com.badsmokes.config.BadSmokesConfig.get().effectStrength),
                        amp, false, true, true));
                if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
                    com.badsmokes.habit.ModAdvancements.award(sp, "good_vibes");
                }
            } else {
                // Effects (1.16.5 parity), shortened by tolerance
                player.addEffect(new MobEffectInstance(ModEffects.NICOTINE_BUZZ,
                        Habit.duration(player, 180 + totalPuffs * 30), cigar ? 1 : 0, false, true, true));
                if (cigar) {
                    player.addEffect(new MobEffectInstance(ModEffects.SMOKERS_CALM,
                            Habit.duration(player, 300 + totalPuffs * 30), 0, false, true, true));
                }
                Habit.onPuff(player, cigar ? 3f : 2f);
            }

            // Slight saturation nibble, flavours the "buzz"
            player.getFoodData().setSaturation(
                    Math.min(player.getFoodData().getSaturationLevel() + 0.5f, 20f));

            // Last puff: mark spent. The animation will finish, then the item
            // is removed by SmokingTickHandler.
            if (puffsLeft <= 0) {
                stack.set(ModComponents.SPENT, true);
            }

            // Tell nearby clients (and this one) about the puff so the
            // arm animation + smoke can play identically everywhere
            com.badsmokes.net.ModPackets.sendPuff(player, hand == InteractionHand.OFF_HAND,
                    cigar, puffsLeft);
        }

        return InteractionResult.SUCCESS;
    }

    /**
     * Suppresses vanilla's re-equip ("down + up") animation whenever this
     * stack's components change.
     *
     * FIRST-PUFF GLITCH FIX: the first puff writes the whole smoking
     * component set onto the stack (puffs/smoke ticks/smoking flag), and
     * every later puff updates them every tick. Vanilla saw a "different"
     * stack, treated it as an item change, and played its quick down-up
     * bounce — visible as the cigarette glitching up and down for a split
     * second on the first puff (and on every smoking tick thereafter).
     * Returning false here is exactly what Fabric's item renderer mixin
     * (fabric-item-api-v1 ItemInHandRenderer#modifyProgressAnimation) uses
     * to keep the hand perfectly still. (This hook was named
     * allowNbtUpdateAnimation in older Fabric; the 26.1 FabricItem API
     * calls it allowComponentsUpdateAnimation.)
     */
    @Override
    public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand,
                                                  ItemStack oldStack, ItemStack newStack) {
        return false;
    }

    // ── static helpers ────────────────────────────────────────────────────────

    /**
     * Puffs remaining.
     *
     * CREATIVE FIX: a stack pulled straight out of the creative menu (or
     * /give) has NO components at all, so this used to default to 0 — the
     * item read as "already finished" and the tick handler binned it the
     * instant it hit your hand. Defaulting to the item's own maxPuffs makes
     * a creative-spawned lit cigarette/cigar fully smokable, exactly like
     * 1.16.5 (whose getPuffsLeft() defaulted to 4 / 8 with no NBT present).
     */
    public static int getPuffs(ItemStack stack) {
        int fallback = stack.getItem() instanceof LitSmokeItem lit ? lit.maxPuffs : 0;
        return stack.getOrDefault(ModComponents.PUFFS_LEFT, fallback);
    }

    public static boolean isSmoking(ItemStack stack) {
        return stack.getOrDefault(ModComponents.IS_SMOKING, false)
                && stack.getOrDefault(ModComponents.SMOKE_TICKS, 0) > 0;
    }

    /**
     * Visual shrink factor for the mouth-rendered item — 1.16.5 exact:
     *   cigarette getPuffScale = 0.30 + 0.70 * puffsLeft / maxPuffs
     *   cigar      getPuffScale = 0.35 + 0.65 * puffsLeft / maxPuffs
     */
    public static float puffScale(ItemStack stack) {
        if (!(stack.getItem() instanceof LitSmokeItem lit)) return 1f;
        int left = getPuffs(stack);
        if (lit.isCigar()) {
            return 0.35f + 0.65f * (left / (float) lit.maxPuffs);
        }
        return 0.30f + 0.70f * (left / (float) lit.maxPuffs);
    }

    /** Legacy two-arg form kept for compatibility with older fabric code. */
    public static float puffScale(ItemStack stack, int maxPuffs) {
        return puffScale(stack);
    }
}
