package com.badsmokes.events;

import com.badsmokes.block.AshtrayBlock;
import com.badsmokes.block.ModBlocks;
import com.badsmokes.component.ModComponents;
import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.item.LitSmokeItem;
import com.badsmokes.item.ModItems;
import com.badsmokes.item.PipeItem;
import com.badsmokes.net.ModPackets;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Smoking meets the world:
 *
 *   - light an unlit smoke (or a packed pipe) straight off a campfire, fire,
 *     torch, lit candle, lit furnace or magma block
 *   - lit smoke on a placed ashtray: stub it out / sneak to rest it on the rim
 *   - two-player stuff (passing, lighting each other, blowing smoke): Sharing
 *   - rain and water put out lit smokes you are holding
 */
public final class WorldInteractions {

    private WorldInteractions() {}

    public static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player.isSpectator()) return InteractionResult.PASS;
            ItemStack stack = player.getItemInHand(hand);
            BlockPos pos = hit.getBlockPos();
            BlockState state = level.getBlockState(pos);

            if (state.is(ModBlocks.ASHTRAY) && stack.getItem() instanceof LitSmokeItem) {
                return AshtrayBlock.useLit(state, level, pos, player, hand);
            }
            if (state.is(ModBlocks.ASHTRAY) && stack.is(ModItems.BUTT)) {
                return AshtrayBlock.useButt(state, level, pos, player, hand);
            }

            boolean pipe = stack.getItem() instanceof PipeItem && PipeItem.isPacked(stack)
                    && !PipeItem.isLit(stack);
            if (ModItems.needsCut(stack) && isHeatSource(state)) {
                if (!level.isClientSide()) {
                    player.sendOverlayMessage(Component.translatable("message.badsmokes.cutter.needs_cut")
                            .withStyle(ChatFormatting.GRAY));
                }
                return InteractionResult.FAIL;
            }
            if ((ModItems.isUnlitSmoke(stack) || pipe) && isHeatSource(state)) {
                if (!level.isClientSide()) {
                    // arm goes out to dip the tip into the flame
                    ModPackets.sendAction(player, hand, ModPackets.Action.OFFER, false);
                    if (pipe) PipeItem.light(stack);
                    else ModItems.lightInHand(player, hand);
                    Vec3 at = hit.getLocation();
                    ((ServerLevel) level).sendParticles(ParticleTypes.SMALL_FLAME,
                            at.x, at.y + 0.05, at.z, 3, 0.03, 0.02, 0.03, 0.005);
                    ((ServerLevel) level).sendParticles(ParticleTypes.SMOKE,
                            at.x, at.y + 0.1, at.z, 3, 0.03, 0.02, 0.03, 0.01);
                    level.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.6f, 1.6f);
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof Player target) || player.isSpectator()) return InteractionResult.PASS;
            // empty hand on someone holding a smoke out: take it
            if (hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty()
                    && Sharing.tryTake(player, target)) {
                return InteractionResult.CONSUME;
            }
            // lit smoke / lighter / matches on someone with an unlit one: light it
            if (Sharing.tryLight(player, target, hand)) {
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        });
    }

    public static boolean isHeatSource(BlockState s) {
        if (CampfireBlock.isLitCampfire(s) || s.is(BlockTags.FIRE) || s.is(Blocks.MAGMA_BLOCK)) return true;
        if (s.getBlock() instanceof TorchBlock) return true;               // incl. wall + soul torches
        if ((s.is(BlockTags.CANDLES) || s.is(BlockTags.CANDLE_CAKES))
                && s.hasProperty(AbstractCandleBlock.LIT) && s.getValue(AbstractCandleBlock.LIT)) return true;
        return s.getBlock() instanceof AbstractFurnaceBlock && s.getValue(AbstractFurnaceBlock.LIT);
    }

    // ── Rain / water ─────────────────────────────────────────────────────────

    /**
     * Called by SmokingTickHandler for a lit smoke held in a hand. Returns
     * true if it went out (the slot has already been replaced).
     */
    static boolean maybeDouse(ServerPlayer player, int slot, ItemStack stack, LitSmokeItem lit) {
        if (!BadSmokesConfig.get().rainPutsOutSmokes || player.tickCount % 40 != 0) return false;
        boolean under = player.isUnderWater();
        boolean rain = player.level().isRainingAt(BlockPos.containing(player.getEyePosition()));
        if (!under && !(rain && player.getRandom().nextFloat() < (lit.isCigar() ? 0.08f : 0.15f))) {
            return false;
        }
        int puffs = LitSmokeItem.getPuffs(stack);
        Item unlit = ModItems.unlitFor(lit);
        boolean salvage = unlit != null && puffs * 2 >= lit.maxPuffs();
        ItemStack back = salvage ? new ItemStack(unlit) : ItemStack.EMPTY;
        if (salvage && lit.isCigar()) back.set(ModComponents.CUT, true);   // already cut once
        player.getInventory().setItem(slot, back);
        player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                SoundSource.PLAYERS, 0.4f, 1.6f);
        Vec3 m = player.getEyePosition().add(player.getLookAngle().scale(0.4));
        player.level().sendParticles(ParticleTypes.SMOKE, m.x, m.y - 0.2, m.z, 5, 0.05, 0.02, 0.05, 0.01);
        player.sendOverlayMessage(Component.translatable(salvage
                ? "message.badsmokes.doused.relight" : "message.badsmokes.doused.ruined",
                stack.getHoverName()).withStyle(ChatFormatting.GRAY));
        return true;
    }
}
