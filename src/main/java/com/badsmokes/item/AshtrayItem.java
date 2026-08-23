package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import com.badsmokes.net.ModPackets;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Stub out a lit cigarette / cigar early.
 *
 * The item is NOT deleted here — it gets a StubTimer and the grinding
 * animation plays out with the cigarette still in hand. SmokingTickHandler
 * destroys it when the timer reaches zero.
 */
public class AshtrayItem extends Item {

    /** Must match the ASHTRAY action length (ticks). */
    public static final int STUB_TICKS = 32;

    public AshtrayItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        ItemStack ashtray = player.getMainHandItem();
        ItemStack offhand = player.getOffhandItem();

        if (!(offhand.getItem() instanceof LitSmokeItem smoke)) {
            return InteractionResult.PASS;
        }
        if (offhand.getOrDefault(ModComponents.STUB_TICKS, 0) > 0) {
            return InteractionResult.FAIL;
        }

        ModPackets.sendAction(player, hand, ModPackets.Action.ASHTRAY, smoke.isCigar());

        if (!level.isClientSide()) {
            offhand.set(ModComponents.IS_SMOKING, false);
            offhand.set(ModComponents.SMOKE_TICKS, 0);
            offhand.set(ModComponents.STUB_TICKS, STUB_TICKS);
        }

        return InteractionResult.SUCCESS;
    }
}
