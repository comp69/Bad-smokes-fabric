package com.badsmokes.tutorial;

import com.badsmokes.item.LitSmokeItem;
import com.badsmokes.item.ModItems;
import com.badsmokes.net.PacketBus;
// PlayerProgressAccess lives in this package now — no import needed
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Server side of the guide. Scans inventory every second, persists progress
 * as a bitmask directly on the player (survives death and relog via mixin),
 * and pushes unlock packets so the client can pop the toast.
 */
public class TutorialTracker {

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.tickCount % 20 != 0) continue;
                scan(player);
            }
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide() && player instanceof ServerPlayer sp
                    && level.getBlockState(hit.getBlockPos())
                            .is(com.badsmokes.block.ModBlocks.TOBACCO_CROP)) {
                unlock(sp, "plant");
            }
            return InteractionResult.PASS;
        });

        ServerPlayerEvents.JOIN.register(TutorialTracker::sync);
        ServerPlayerEvents.AFTER_RESPAWN.register((oldP, newP, alive) -> sync(newP));
    }

    private static void scan(ServerPlayer player) {
        long bits = PlayerProgressAccess.of(player).badsmokes$getProgress();
        long before = bits;

        for (TutorialSteps.Step s : TutorialSteps.all()) {
            if (TutorialSteps.has(bits, s.id())) continue;
            if (detect(player, s.id())) {
                bits = TutorialSteps.withAncestors(bits, s.id());
            }
        }

        if (bits != before) {
            PlayerProgressAccess.of(player).badsmokes$setProgress(bits);
            long diff = bits & ~before;
            for (TutorialSteps.Step s : TutorialSteps.all()) {
                if ((diff & TutorialSteps.bit(s.id())) != 0) {
                    PacketBus.stepUnlock(player, s.id());
                }
            }
            sync(player);
        }
    }

    private static void unlock(ServerPlayer player, String stepId) {
        long bits = PlayerProgressAccess.of(player).badsmokes$getProgress();
        if (TutorialSteps.has(bits, stepId)) return;
        long next = TutorialSteps.withAncestors(bits, stepId);
        PlayerProgressAccess.of(player).badsmokes$setProgress(next);

        long diff = next & ~bits;
        for (TutorialSteps.Step s : TutorialSteps.all()) {
            if ((diff & TutorialSteps.bit(s.id())) != 0) {
                PacketBus.stepUnlock(player, s.id());
            }
        }
        sync(player);
    }

    private static void sync(ServerPlayer player) {
        PacketBus.syncTutorial(player,
                PlayerProgressAccess.of(player).badsmokes$getProgress());
    }

    // ── What unlocks what ────────────────────────────────────────────────────

    private static boolean detect(ServerPlayer player, String id) {
        return switch (id) {
            case "seeds"      -> has(player, ModItems.TOBACCO_SEEDS);
            case "harvest"    -> has(player, ModItems.TOBACCO_LEAF);
            case "dry"        -> has(player, ModItems.DRIED_TOBACCO);
            case "supplies"   -> has(player, ModItems.ROLLING_PAPER)
                                || has(player, ModItems.FILTER);
            case "roll"       -> has(player, ModItems.CIGARETTE);
            case "wrapper"    -> has(player, ModItems.CIGAR_WRAPPER);
            case "cigar"      -> has(player, ModItems.CIGAR);
            case "cuban"      -> has(player, ModItems.CUBAN_CIGAR);
            case "premium"    -> has(player, ModItems.PREMIUM_CIGARETTE);
            case "pack"       -> has(player, ModItems.CIGARETTE_PACK);
            case "gold"       -> has(player, ModItems.GOLD_LIGHTER);
            case "ashtray"    -> has(player, ModItems.ASHTRAY);
            case "holder"     -> has(player, ModItems.CIGARETTE_HOLDER);
            case "rack"       -> has(player, ModItems.DRYING_RACK);
            case "table"      -> has(player, ModItems.ROLLING_TABLE);
            case "fire_cured" -> has(player, ModItems.FIRE_CURED_TOBACCO);
            case "humidor"    -> has(player, ModItems.HUMIDOR);
            case "pipe"       -> has(player, ModItems.PIPE);
            case "gum"        -> has(player, ModItems.NICOTINE_GUM);
            case "pass"       -> isSmokingNow(player);
            case "cutter"     -> has(player, ModItems.CIGAR_CUTTER);
            case "litter"     -> has(player, ModItems.BUTT);
            case "vending"    -> has(player, ModItems.VENDING_MACHINE);
            case "slots"      -> has(player, ModItems.SLOT_MACHINE) || has(player, ModItems.MACHINE_KEY);
            case "cannabis"   -> has(player, ModItems.CANNABIS_SEEDS) || has(player, ModItems.CANNABIS_BUD);
            case "joint"      -> has(player, ModItems.JOINT) || has(player, ModItems.LIT_JOINT);
            case "fire"       -> has(player, ModItems.LIGHTER)
                                || has(player, ModItems.MATCHES)
                                || has(player, ModItems.GOLD_LIGHTER);
            case "light"      -> hasLit(player) || pipeLit(player);
            case "smoke"      -> isSmokingNow(player);
            case "connoisseur" -> has(player, ModItems.CIGARETTE)
                                && has(player, ModItems.PREMIUM_CIGARETTE)
                                && has(player, ModItems.CIGAR)
                                && has(player, ModItems.CUBAN_CIGAR)
                                && has(player, ModItems.CIGARETTE_PACK)
                                && has(player, ModItems.CIGARETTE_HOLDER)
                                && has(player, ModItems.GOLD_LIGHTER)
                                && has(player, ModItems.ASHTRAY);
            default -> false;
        };
    }

    private static boolean has(ServerPlayer player, Item item) {
        for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
            if (s.is(item)) return true;
        }
        return player.getOffhandItem().is(item);
    }

    private static boolean hasLit(ServerPlayer player) {
        for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
            if (s.getItem() instanceof LitSmokeItem) return true;
        }
        return player.getMainHandItem().getItem() instanceof LitSmokeItem
            || player.getOffhandItem().getItem() instanceof LitSmokeItem;
    }

    private static boolean pipeLit(ServerPlayer player) {
        return com.badsmokes.item.PipeItem.isLit(player.getMainHandItem())
            || com.badsmokes.item.PipeItem.isLit(player.getOffhandItem());
    }

    private static boolean isSmokingNow(ServerPlayer player) {
        return LitSmokeItem.isSmoking(player.getMainHandItem())
            || LitSmokeItem.isSmoking(player.getOffhandItem());
    }
}
