package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import com.badsmokes.net.ModPackets;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Stub out a lit cigarette / cigar early.
 *
 * The item is NOT deleted here — it gets a StubTimer and the grinding
 * animation plays out with the cigarette still in hand. SmokingTickHandler
 * destroys it (and plays the hiss) when the timer reaches zero.
 *
 * NOTE: 1.16.5 removed the item instantly on click, but it also had no
 * grinding gesture. Since this port keeps the gesture, deleting instantly
 * made the cigarette vanish the moment the animation STARTED. Deferring
 * destruction to the end of the gesture is what you actually want and is
 * what the pre-port Fabric code did — restored here.
 *
 * It is also a block item: right-clicking a block with it places an ashtray
 * (see AshtrayBlock) — unless a lit smoke is in your off hand, in which case
 * you stub it out as before, wherever you happen to be looking.
 */
public class AshtrayItem extends BlockItem {

    /** Must match the ASHTRAY action length (ticks) in SmokingAnimState. */
    public static final int STUB_TICKS = 32;

    public AshtrayItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && context.getHand() == InteractionHand.MAIN_HAND
                && player.getOffhandItem().getItem() instanceof LitSmokeItem) {
            return use(context.getLevel(), player, InteractionHand.MAIN_HAND);
        }
        return super.useOn(context);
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
        // Already being stubbed out — don't restart the grind
        if (offhand.getOrDefault(ModComponents.STUB_TICKS, 0) > 0) {
            return InteractionResult.FAIL;
        }

        ModPackets.sendAction(player, hand, ModPackets.Action.ASHTRAY, smoke.isCigar());

        if (!level.isClientSide()) {
            // Stop the smoking cycle, then let the grind play out. The item
            // stays visible in hand for the whole animation.
            offhand.set(ModComponents.IS_SMOKING, false);
            offhand.set(ModComponents.SMOKE_TICKS, 0);
            offhand.set(ModComponents.STUB_TICKS, STUB_TICKS);
        }

        // CONSUME = no vanilla arm swing; the stubbing gesture owns the hand
        return InteractionResult.CONSUME;
    }
}
