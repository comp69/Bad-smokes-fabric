package com.badsmokes.block;

import com.badsmokes.block.entity.ModBlockEntities;
import com.badsmokes.block.entity.SlotMachineBlockEntity;
import com.badsmokes.component.ModComponents;
import com.badsmokes.item.ModItems;
import com.badsmokes.item.SlotMachineItem;
import com.badsmokes.net.KeyState;
import com.badsmokes.net.ModPackets;
import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * One-armed bandit.
 *
 * PLAYING (machine locked, the yellow lamp is on)
 *   right-click with copper / iron / gold / emerald / diamond / netherite
 *   (ingots or gems, or their blocks for 9x) ... pays in, buys spins:
 *       copper 1, iron 2, gold 3, emerald 4, diamond 8, netherite 32
 *     (hold Alternate Use / Sneak to feed the whole stack in at once)
 *   right-click anything else / empty hand ...... pull the lever, one spin
 *       3 of a kind = a whole stack from the prizes, a pair = one item
 *
 * OWNER (whoever holds this machine's key; the crafter gets it)
 *   key + right-click ... unlock (and open it) / lock it again
 *   unlocked: right-click with the key in either hand opens it:
 *     top 3 rows = prizes (ANY items, any mod), bottom row = the takings
 *   only a key holder can break it (everything inside drops)
 */
public class SlotMachineBlock extends BaseEntityBlock {

    public static final MapCodec<SlotMachineBlock> CODEC = simpleCodec(SlotMachineBlock::new);

    public static final int SYMBOLS = 6;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** Locked = open for play. Unlocked = closed for restocking. */
    public static final BooleanProperty LOCKED = BooleanProperty.create("locked");
    public static final BooleanProperty LEVER = BooleanProperty.create("lever");
    public static final BooleanProperty SPINNING = BooleanProperty.create("spinning");
    public static final IntegerProperty R1 = IntegerProperty.create("r1", 0, SYMBOLS - 1);
    public static final IntegerProperty R2 = IntegerProperty.create("r2", 0, SYMBOLS - 1);
    public static final IntegerProperty R3 = IntegerProperty.create("r3", 0, SYMBOLS - 1);
    public static final IntegerProperty[] REELS = {R1, R2, R3};

    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(
            Shapes.or(Block.box(1, 0, 3, 15, 16, 15), Block.box(4, 1, 1, 12, 3, 3)));

    public SlotMachineBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(LOCKED, true).setValue(LEVER, false).setValue(SPINNING, false)
                .setValue(R1, 3).setValue(R2, 3).setValue(R3, 3));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, LOCKED, LEVER, SPINNING, R1, R2, R3);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SlotMachineBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null
                : createTickerHelper(type, ModBlockEntities.SLOT_MACHINE, SlotMachineBlockEntity::serverTick);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    // ── ownership ────────────────────────────────────────────────────────────

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof SlotMachineBlockEntity be)) return;
        if (be.lockId() == 0) {
            // a machine without a key (creative, /give): cut one for the placer
            int id = SlotMachineItem.newLockId(level.getRandom());
            be.setLockId(id);
            if (placer instanceof Player p) SlotMachineItem.giveKey(p, id);
        }
    }

    private static boolean fits(ItemStack key, SlotMachineBlockEntity be) {
        return key.is(ModItems.MACHINE_KEY) && be.lockId() != 0
                && key.getOrDefault(ModComponents.LOCK_ID, -1) == be.lockId();
    }

    public static boolean holdsKey(Player p, SlotMachineBlockEntity be) {
        return fits(p.getMainHandItem(), be) || fits(p.getOffhandItem(), be);
    }

    /**
     * Only someone who HAS the key can break it (prizes + takings inside):
     * anywhere in their inventory, in a bundle or shulker box in it, or in
     * their ender chest (KeyFinder).
     */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof SlotMachineBlockEntity be && !player.isCreative()
                && !com.badsmokes.util.KeyFinder.hasKey(player, be.lockId())) {
            return 0f;
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    /** Hitting it without the key anywhere on you: say why it will not break. */
    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (!level.isClientSide() && !player.isCreative()
                && level.getBlockEntity(pos) instanceof SlotMachineBlockEntity be
                && !com.badsmokes.util.KeyFinder.hasKey(player, be.lockId())) {
            BlockHelp.hint(player, "slot.need_key_to_break");
        }
        super.attack(state, level, pos, player);
    }

    // ── use ──────────────────────────────────────────────────────────────────

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SlotMachineBlockEntity be)) return InteractionResult.PASS;
        if (stack.is(ModItems.MACHINE_KEY)) {
            if (!fits(stack, be)) {
                BlockHelp.hint(player, "slot.wrong_key");
                return InteractionResult.SUCCESS;
            }
            if (!level.isClientSide()) toggleLock(state, level, pos, player, hand, be);
            return InteractionResult.CONSUME;
        }
        if (!state.getValue(LOCKED)) return openOrRefuse(level, pos, player, be);
        int value = SlotMachineBlockEntity.value(stack);
        if (value > 0) {
            if (!level.isClientSide()) pay(stack, level, pos, player, hand, be);
            return InteractionResult.CONSUME;
        }
        if (!level.isClientSide()) pull(state, level, pos, player, be);
        return InteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SlotMachineBlockEntity be)) return InteractionResult.PASS;
        if (!state.getValue(LOCKED)) return openOrRefuse(level, pos, player, be);
        if (!level.isClientSide()) pull(state, level, pos, player, be);
        return InteractionResult.CONSUME;
    }

    private static InteractionResult openOrRefuse(Level level, BlockPos pos, Player player, SlotMachineBlockEntity be) {
        if (!holdsKey(player, be)) {
            BlockHelp.hint(player, "slot.closed");
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) open(player, be);
        return InteractionResult.SUCCESS;
    }

    private static void open(Player player, SlotMachineBlockEntity be) {
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new ChestMenu(MenuType.GENERIC_9x4, id, inv, be.storage(), 4),
                Component.translatable("container.badsmokes.slot_machine")));
    }

    private static void toggleLock(BlockState state, Level level, BlockPos pos, Player player,
                                   InteractionHand hand, SlotMachineBlockEntity be) {
        if (be.spinning()) {
            BlockHelp.hint(player, "slot.busy");
            return;
        }
        boolean lock = !state.getValue(LOCKED);
        level.setBlock(pos, state.setValue(LOCKED, lock), 3);
        ModPackets.sendAction(player, hand, ModPackets.Action.KEY_TURN, lock);
        level.playSound(null, pos, lock ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_OPEN,
                SoundSource.BLOCKS, 0.6f, 1.6f);
        if (lock) {
            player.sendOverlayMessage(Component.translatable("message.badsmokes.slot.locked",
                    countPrizes(be)).withStyle(ChatFormatting.GREEN));
        } else {
            open(player, be);
        }
    }

    private static int countPrizes(SlotMachineBlockEntity be) {
        int n = 0;
        for (int i = 0; i < SlotMachineBlockEntity.PRIZES; i++) n += be.items().get(i).isEmpty() ? 0 : 1;
        return n;
    }

    private static void pay(ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand,
                            SlotMachineBlockEntity be) {
        if (be.spinning()) {
            BlockHelp.hint(player, "slot.busy");
            return;
        }
        if (!be.creditsBelongTo(player)) {
            BlockHelp.hint(player, "slot.not_yours");
            return;
        }
        if (!be.hasPrizes()) {
            BlockHelp.hint(player, "slot.empty");
            return;
        }
        int want = KeyState.alt(player) ? stack.getCount() : 1;
        int room = (SlotMachineBlockEntity.MAX_CREDITS - be.credits()) / SlotMachineBlockEntity.value(stack);
        want = Math.min(want, Math.max(0, room));
        if (want <= 0) {
            BlockHelp.hint(player, "slot.max_credits");
            return;
        }
        int paid = be.bank(stack, want, player);
        if (paid <= 0) {
            BlockHelp.hint(player, "slot.full");
            return;
        }
        if (!player.isCreative()) stack.shrink(paid);
        ModPackets.sendAction(player, hand, ModPackets.Action.VEND, false);
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7f, 1.8f);
        player.sendOverlayMessage(Component.translatable("message.badsmokes.slot.credits", be.credits())
                .withStyle(ChatFormatting.YELLOW));
    }

    private static void pull(BlockState state, Level level, BlockPos pos, Player player, SlotMachineBlockEntity be) {
        if (be.spinning()) return;
        if (be.credits() <= 0) {
            BlockHelp.hint(player, "slot.insert");
            return;
        }
        if (!be.creditsBelongTo(player)) {
            BlockHelp.hint(player, "slot.not_yours");
            return;
        }
        if (!be.hasPrizes()) {
            BlockHelp.hint(player, "slot.empty");
            return;
        }
        ModPackets.sendAction(player, InteractionHand.MAIN_HAND, ModPackets.Action.PULL, false);
        be.pull((ServerPlayer) player);
    }
}
