package com.badsmokes.block;

import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.item.ModItems;
import com.badsmokes.net.ModPackets;
import com.badsmokes.util.ServerTasks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import java.util.function.Supplier;

/**
 * A two-block-tall cigarette machine.
 *
 *   right-click empty-handed ..... next product (the action bar shows it + price)
 *   right-click with emeralds .... pay; your hand feeds the coin slot and
 *                                  presses the button, then the product
 *                                  clunks out of the tray at the bottom
 */
public class VendingMachineBlock extends Block {

    public static final MapCodec<VendingMachineBlock> CODEC = simpleCodec(VendingMachineBlock::new);

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final IntegerProperty PRODUCT = IntegerProperty.create("product", 0, 7);

    /** Ticks from paying to the product dropping (matches the VEND gesture). */
    private static final int DISPENSE_AT = 16;

    private record Product(Supplier<Item> item, int count, int price) {}

    private static final Product[] PRODUCTS = {
            new Product(() -> ModItems.CIGARETTE_PACK, 1, 4),
            new Product(() -> ModItems.CIGARETTE, 4, 1),
            new Product(() -> ModItems.MATCHES, 6, 1),
            new Product(() -> ModItems.ROLLING_PAPER, 8, 1),
            new Product(() -> ModItems.CIGAR, 1, 2),
            new Product(() -> ModItems.LIGHTER, 1, 3),
            new Product(() -> ModItems.NICOTINE_GUM, 3, 2),
            new Product(() -> ModItems.CIGAR_CUTTER, 1, 2),
    };

    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(
            Block.box(1, 0, 1, 15, 16, 15));

    public VendingMachineBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(HALF, DoubleBlockHalf.LOWER).setValue(PRODUCT, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, HALF, PRODUCT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    // ── Two halves (door-style) ──────────────────────────────────────────────

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        Level level = ctx.getLevel();
        if (pos.getY() >= level.getMaxY() || !level.getBlockState(pos.above()).canBeReplaced(ctx)) {
            return null;
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), 3);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) return true;
        BlockState below = level.getBlockState(pos.below());
        return below.is(this) && below.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                     BlockPos pos, Direction dir, BlockPos neighborPos,
                                     BlockState neighborState, RandomSource random) {
        DoubleBlockHalf half = state.getValue(HALF);
        boolean towardOther = dir.getAxis() == Direction.Axis.Y
                && (half == DoubleBlockHalf.LOWER) == (dir == Direction.UP);
        if (towardOther) {
            boolean ok = neighborState.is(this) && neighborState.getValue(HALF) != half;
            if (!ok) return Blocks.AIR.defaultBlockState();
            // keep both halves on the same product
            return state.setValue(PRODUCT, neighborState.getValue(PRODUCT));
        }
        return super.updateShape(state, level, ticks, pos, dir, neighborPos, neighborState, random);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.isCreative() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockPos below = pos.below();
            BlockState b = level.getBlockState(below);
            if (b.is(this) && b.getValue(HALF) == DoubleBlockHalf.LOWER) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), 35);
                level.levelEvent(player, 2001, below, Block.getId(b));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    // ── Buying ───────────────────────────────────────────────────────────────

    private static BlockPos lower(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    private static Component describe(int i) {
        Product p = PRODUCTS[i];
        return Component.translatable("message.badsmokes.vending.item", p.count(),
                new ItemStack(p.item().get()).getHoverName(), p.price());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Items.EMERALD)) {
            return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        }
        int idx = state.getValue(PRODUCT);
        Product p = PRODUCTS[idx];
        if (stack.getCount() < p.price()) {
            BlockHelp.hint(player, "vending.short", p.price(), describe(idx));
            if (!level.isClientSide()) {
                level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.5f, 1.4f);
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) {
            ServerLevel sl = (ServerLevel) level;
            BlockPos base = lower(state, pos);
            Direction face = state.getValue(FACING);
            stack.consume(p.price(), player);
            ModPackets.sendAction(player, hand, ModPackets.Action.VEND, false);
            // coin drops in, the button clicks, the machine whirs, out it comes
            ServerTasks.later(5, () -> sl.playSound(null, base.above(), SoundEvents.CHAIN_PLACE,
                    SoundSource.BLOCKS, 0.6f, 1.9f));
            ServerTasks.later(11, () -> sl.playSound(null, base.above(), SoundEvents.STONE_BUTTON_CLICK_ON,
                    SoundSource.BLOCKS, 0.5f, 1.2f));
            ServerTasks.later(DISPENSE_AT, () -> dispense(sl, base, face, p, player));
        }
        return InteractionResult.CONSUME;
    }

    private static void dispense(ServerLevel level, BlockPos base, Direction face, Product p, Player buyer) {
        if (!level.getBlockState(base).is(ModBlocks.VENDING_MACHINE)) return;
        Vec3 out = Vec3.atBottomCenterOf(base).add(face.getStepX() * 0.62, 0.22, face.getStepZ() * 0.62);
        ItemEntity e = new ItemEntity(level, out.x, out.y, out.z, new ItemStack(p.item().get(), p.count()),
                face.getStepX() * 0.08, 0.06, face.getStepZ() * 0.08);
        e.setDefaultPickUpDelay();
        level.addFreshEntity(e);
        level.playSound(null, base, SoundEvents.DISPENSER_DISPENSE, SoundSource.BLOCKS, 0.7f, 1.1f);
        level.sendParticles(ParticleTypes.SMOKE, out.x, out.y + 0.05, out.z, 3, 0.05, 0.02, 0.05, 0.005);
        ModAdvancements.award(buyer, "vending");
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        int next = (state.getValue(PRODUCT) + 1) % PRODUCTS.length;
        if (!level.isClientSide()) {
            BlockPos base = lower(state, pos);
            BlockState lowerState = level.getBlockState(base);
            if (lowerState.is(this)) {
                level.setBlock(base, lowerState.setValue(PRODUCT, next), 3);
                BlockPos top = base.above();
                BlockState upper = level.getBlockState(top);
                if (upper.is(this)) level.setBlock(top, upper.setValue(PRODUCT, next), 3);
            }
            level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4f, 1.6f);
            BlockHelp.hint(player, "vending.select", describe(next));
            ModPackets.sendAction(player, InteractionHand.MAIN_HAND, ModPackets.Action.VEND, true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        // a faint buzz of light behind the glass now and then
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER && random.nextInt(40) == 0) {
            Direction f = state.getValue(FACING);
            level.addParticle(ParticleTypes.WAX_ON,
                    pos.getX() + 0.5 + f.getStepX() * 0.52 + (random.nextDouble() - 0.5) * 0.5,
                    pos.getY() + 0.3 + random.nextDouble() * 0.5,
                    pos.getZ() + 0.5 + f.getStepZ() * 0.52 + (random.nextDouble() - 0.5) * 0.5,
                    0, 0, 0);
        }
    }
}
