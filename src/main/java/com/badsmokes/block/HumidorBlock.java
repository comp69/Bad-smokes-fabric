package com.badsmokes.block;

import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.item.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * A cedar box that ages cigars into Cuban Cigars.
 *
 *   right-click with Cigars ......... put up to 4 inside (opening the lid
 *                                     restarts the batch's aging)
 *   wait about 4 minutes ............ they darken and get a red band
 *   right-click empty-handed ........ take an aged one out / check progress
 *   sneak + empty hand .............. take one out early (still a Cigar)
 */
public class HumidorBlock extends Block {

    public static final MapCodec<HumidorBlock> CODEC = simpleCodec(HumidorBlock::new);

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CIGARS = IntegerProperty.create("cigars", 0, 4);
    /** 0..3 aging, 4 aged. */
    public static final IntegerProperty AGE = IntegerProperty.create("age", 0, 4);

    public static final int MAX_CIGARS = 4;
    private static final int STEP_TICKS = 1200;

    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(
            Block.box(1, 0, 3, 15, 7, 13));

    public HumidorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(CIGARS, 0).setValue(AGE, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, CIGARS, AGE);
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

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    private static boolean aged(BlockState s) {
        return s.getValue(CIGARS) > 0 && s.getValue(AGE) >= 4;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.is(ModItems.CUBAN_CIGAR)) {
            BlockHelp.hint(player, "humidor.already");
            return InteractionResult.SUCCESS;
        }
        if (!stack.is(ModItems.CIGAR)) {
            return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        }
        int cigars = state.getValue(CIGARS);
        if (aged(state)) {
            BlockHelp.hint(player, "humidor.take_first");
            return InteractionResult.SUCCESS;
        }
        if (cigars >= MAX_CIGARS) {
            BlockHelp.hint(player, "humidor.full");
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) {
            boolean restarted = cigars > 0 && state.getValue(AGE) > 0;
            stack.consume(1, player);
            level.setBlockAndUpdate(pos, state.setValue(CIGARS, cigars + 1).setValue(AGE, 0));
            level.scheduleTick(pos, this, stepTicks());
            level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.BLOCKS, 0.7f, 1.2f);
            BlockHelp.hint(player, restarted ? "humidor.restarted" : "humidor.sealed");
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        int cigars = state.getValue(CIGARS);
        if (cigars == 0) {
            BlockHelp.hint(player, "humidor.empty");
            return InteractionResult.SUCCESS;
        }
        boolean aged = aged(state);
        if (!aged && !com.badsmokes.net.KeyState.alt(player)) {
            BlockHelp.hint(player, "humidor.progress", BlockHelp.pct(state.getValue(AGE), 4));
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) {
            BlockHelp.give(player, level, pos, new ItemStack(aged ? ModItems.CUBAN_CIGAR : ModItems.CIGAR));
            int left = cigars - 1;
            level.setBlockAndUpdate(pos, state.setValue(CIGARS, left).setValue(AGE, left == 0 ? 0 : state.getValue(AGE)));
            level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 0.7f, 1.2f);
        }
        return InteractionResult.SUCCESS;
    }

    private static int stepTicks() {
        return Math.max(20, Math.round(STEP_TICKS / BadSmokesConfig.get().agingSpeed));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int age = state.getValue(AGE);
        if (state.getValue(CIGARS) == 0 || age >= 4) return;
        level.setBlockAndUpdate(pos, state.setValue(AGE, age + 1));
        if (age + 1 < 4) {
            level.scheduleTick(pos, this, stepTicks());
        } else {
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 0.8f);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5,
                    pos.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.0);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        int cigars = state.getValue(CIGARS);
        if (cigars > 0) {
            popResource(level, pos, new ItemStack(aged(state) ? ModItems.CUBAN_CIGAR : ModItems.CIGAR, cigars));
        }
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }
}
