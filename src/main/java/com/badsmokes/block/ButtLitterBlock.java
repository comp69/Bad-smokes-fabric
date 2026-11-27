package com.badsmokes.block;

import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.item.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Litter: butts flicked onto the ground pile up here (1-4) and stay until
 * someone sweeps them up, or they very slowly rot away.
 *
 *   right-click (or break) ... sweep up: you get the butts plus a little XP
 */
public class ButtLitterBlock extends Block {

    public static final MapCodec<ButtLitterBlock> CODEC = simpleCodec(ButtLitterBlock::new);
    public static final IntegerProperty BUTTS = IntegerProperty.create("butts", 1, 4);

    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 1, 14);

    public ButtLitterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BUTTS, 1));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(BUTTS);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                     BlockPos pos, Direction dir, BlockPos neighborPos,
                                     BlockState neighborState, RandomSource random) {
        return dir == Direction.DOWN && !canSurvive(state, level, pos)
                ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, dir, neighborPos, neighborState, random);
    }

    /** Can a butt be dropped onto this spot? */
    public static boolean canLitter(Level level, BlockPos pos) {
        BlockState at = level.getBlockState(pos);
        if (at.is(ModBlocks.BUTT_LITTER)) return at.getValue(BUTTS) < 4;
        if (!at.isAir()) return false;
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    /** Adds one butt at pos (call {@link #canLitter} first). */
    public static void addButt(Level level, BlockPos pos) {
        BlockState at = level.getBlockState(pos);
        if (at.is(ModBlocks.BUTT_LITTER)) {
            level.setBlockAndUpdate(pos, at.setValue(BUTTS, Math.min(4, at.getValue(BUTTS) + 1)));
        } else {
            level.setBlockAndUpdate(pos, ModBlocks.BUTT_LITTER.defaultBlockState());
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            int n = state.getValue(BUTTS);
            ServerLevel sl = (ServerLevel) level;
            sl.removeBlock(pos, false);
            BlockHelp.give(player, sl, pos, new ItemStack(ModItems.BUTT, n));
            ExperienceOrb.award(sl, pos.getCenter(), n);
            sl.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, 0.6f, 1.3f);
            sl.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5,
                    6, 0.2, 0.02, 0.2, 0.0);
            BlockHelp.hint(player, "litter.swept", n);
            ModAdvancements.award(player, "clean_streets");
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && !player.isCreative()) {
            // breaking it counts as sweeping too (the loot table drops the butts)
            ExperienceOrb.award((ServerLevel) level, pos.getCenter(), state.getValue(BUTTS));
            ModAdvancements.award(player, "clean_streets");
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // rots away very slowly (faster in the rain)
        float chance = level.isRainingAt(pos.above()) ? 0.03f : 0.01f;
        if (random.nextFloat() >= chance) return;
        int n = state.getValue(BUTTS);
        if (n <= 1) level.removeBlock(pos, false);
        else level.setBlockAndUpdate(pos, state.setValue(BUTTS, n - 1));
    }
}
