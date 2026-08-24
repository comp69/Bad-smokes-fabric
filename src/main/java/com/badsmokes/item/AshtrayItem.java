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
 * destroys it (and plays the hiss) when the timer reaches zero.
 *
 * NOTE: 1.16.5 removed the item instantly on click, but it also had no
 * grinding gesture. Since this port keeps the gesture, deleting instantly
 * made the cigarette vanish the moment the animation STARTED. Deferring
 * destruction to the end of the gesture is what you actually want and is
 * what the pre-port Fabric code did — restored here.
 */
public class AshtrayItem extends Item {

    /** Must match the ASHTRAY action length (ticks) in SmokingAnimState. */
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

        return InteractionResult.SUCCESS;
    }
}
