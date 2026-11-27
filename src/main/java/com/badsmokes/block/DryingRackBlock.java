package com.badsmokes.block;

import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.item.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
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
 * Hang tobacco leaves up to cure them.
 *
 *   right-click with Tobacco Leaves ... hang up to 4 (only while the batch is fresh)
 *   ...or Cannabis Buds .............. same, cures into Dried Cannabis (no mixing)
 *   wait ............................... leaves go green -> limp -> golden -> brown
 *   right-click when brown ............. collect Dried Tobacco
 *   sneak + right-click empty-handed ... take the leaves back down early
 *
 * About 75 seconds per batch. A lit campfire (or fire) up to 3 blocks
 * underneath doubles the speed and smokes the leaves into Fire-Cured
 * Tobacco instead; hot biomes speed it up, rain slows it down.
 */
public class DryingRackBlock extends Block {

    public static final MapCodec<DryingRackBlock> CODEC = simpleCodec(DryingRackBlock::new);

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty LEAVES = IntegerProperty.create("leaves", 0, 4);
    /** 0 fresh, 1 wilting, 2 golden, 3 cured. */
    public static final IntegerProperty CURE = IntegerProperty.create("cure", 0, 3);
    /** Smoke reached the leaves while they cured. */
    public static final BooleanProperty SMOKED = BooleanProperty.create("smoked");
    /** Hanging cannabis buds instead of tobacco leaves. */
    public static final BooleanProperty HERB = BooleanProperty.create("herb");

    public static final int MAX_LEAVES = 4;
    private static final int STEP_TICKS = 500;

    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(
            Shapes.or(Block.box(0, 0, 6.5, 16, 16, 9.5)));

    public DryingRackBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(LEAVES, 0).setValue(CURE, 0).setValue(SMOKED, false).setValue(HERB, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, LEAVES, CURE, SMOKED, HERB);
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

    // ── Interaction ──────────────────────────────────────────────────────────

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        int leaves = state.getValue(LEAVES);
        int cure = state.getValue(CURE);

        if (leaves > 0 && cure >= 3) {               // done: any click collects
            collect(state, level, pos, player);
            return InteractionResult.SUCCESS;
        }
        boolean bud = stack.is(ModItems.CANNABIS_BUD);
        if (!stack.is(ModItems.TOBACCO_LEAF) && !bud) {
            return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        }
        if (leaves > 0 && state.getValue(HERB) != bud) {
            BlockHelp.hint(player, "rack.mixed");
            return InteractionResult.SUCCESS;
        }
        if (leaves > 0 && cure > 0) {
            BlockHelp.hint(player, "rack.busy");
            return InteractionResult.SUCCESS;
        }
        if (leaves >= MAX_LEAVES) {
            BlockHelp.hint(player, "rack.full");
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) {
            stack.consume(1, player);
            level.setBlockAndUpdate(pos, state.setValue(LEAVES, leaves + 1).setValue(CURE, 0)
                    .setValue(SMOKED, false).setValue(HERB, bud));
            level.scheduleTick(pos, this, stepTicks(level, pos));
            level.playSound(null, pos, SoundEvents.AZALEA_LEAVES_PLACE, SoundSource.BLOCKS, 0.8f, 1.1f);
            if (leaves + 1 == MAX_LEAVES) BlockHelp.hint(player, "rack.hung");
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        int leaves = state.getValue(LEAVES);
        if (leaves == 0) {
            BlockHelp.hint(player, "rack.empty");
            return InteractionResult.SUCCESS;
        }
        if (state.getValue(CURE) >= 3) {
            collect(state, level, pos, player);
            return InteractionResult.SUCCESS;
        }
        if (com.badsmokes.net.KeyState.alt(player)) {
            if (!level.isClientSide()) {
                BlockHelp.give(player, level, pos, new ItemStack(
                        state.getValue(HERB) ? ModItems.CANNABIS_BUD : ModItems.TOBACCO_LEAF, leaves));
                level.setBlockAndUpdate(pos, empty(state));
                level.playSound(null, pos, SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.BLOCKS, 0.8f, 1.0f);
            }
            return InteractionResult.SUCCESS;
        }
        boolean heat = heatBelow(level, pos);
        BlockHelp.hint(player, heat ? "rack.progress_smoke" : "rack.progress",
                BlockHelp.pct(state.getValue(CURE), 3));
        return InteractionResult.SUCCESS;
    }

    private void collect(BlockState state, Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) return;
        boolean smoked = state.getValue(SMOKED);
        Item result = state.getValue(HERB) ? ModItems.DRIED_CANNABIS
                : smoked ? ModItems.FIRE_CURED_TOBACCO : ModItems.DRIED_TOBACCO;
        BlockHelp.give(player, level, pos, new ItemStack(result, state.getValue(LEAVES)));
        level.setBlockAndUpdate(pos, empty(state));
        level.playSound(null, pos, SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 0.8f, 0.9f);
        ModAdvancements.award(player, "hang_em_high");
    }

    private static BlockState empty(BlockState state) {
        return state.setValue(LEAVES, 0).setValue(CURE, 0).setValue(SMOKED, false).setValue(HERB, false);
    }

    // ── Curing ───────────────────────────────────────────────────────────────

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int leaves = state.getValue(LEAVES);
        int cure = state.getValue(CURE);
        if (leaves == 0 || cure >= 3) return;

        boolean heat = heatBelow(level, pos);
        BlockState next = state.setValue(CURE, cure + 1)
                .setValue(SMOKED, state.getValue(SMOKED) || heat);
        level.setBlockAndUpdate(pos, next);
        if (cure + 1 < 3) {
            level.scheduleTick(pos, this, stepTicks(level, pos));
        } else {
            level.playSound(null, pos, SoundEvents.AZALEA_LEAVES_STEP, SoundSource.BLOCKS, 0.8f, 0.7f);
        }
    }

    private static int stepTicks(Level level, BlockPos pos) {
        float t = STEP_TICKS / BadSmokesConfig.get().dryingSpeed;
        if (heatBelow(level, pos)) t *= 0.5f;
        if (level.getBiome(pos).value().getBaseTemperature() >= 1.0f) t *= 0.7f;
        if (level.isRainingAt(pos)) t *= 2f;
        return Math.max(20, Math.round(t));
    }

    /** Lit campfire, fire, magma or lava within 3 blocks straight below. */
    public static boolean heatBelow(Level level, BlockPos pos) {
        for (int i = 1; i <= 3; i++) {
            BlockPos p = pos.below(i);
            BlockState s = level.getBlockState(p);
            if (CampfireBlock.isLitCampfire(s) || s.is(BlockTags.FIRE) || s.is(Blocks.MAGMA_BLOCK)
                    || s.is(Blocks.LAVA)) {
                return true;
            }
            if (!s.isAir() && !s.is(BlockTags.CAMPFIRES)) {
                // smoke passes through open space only; a solid block blocks it
                if (s.isCollisionShapeFullBlock(level, p)) return false;
            }
        }
        return false;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LEAVES) == 0 || state.getValue(CURE) >= 3) return;
        if (random.nextInt(4) == 0 && heatBelow(level, pos)) {
            level.addParticle(ParticleTypes.SMOKE, pos.getX() + 0.2 + random.nextDouble() * 0.6,
                    pos.getY() + 0.3 + random.nextDouble() * 0.4, pos.getZ() + 0.5, 0, 0.02, 0);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        int leaves = state.getValue(LEAVES);
        if (leaves > 0) {
            boolean herb = state.getValue(HERB);
            Item drop = state.getValue(CURE) < 3 ? (herb ? ModItems.CANNABIS_BUD : ModItems.TOBACCO_LEAF)
                    : herb ? ModItems.DRIED_CANNABIS
                    : state.getValue(SMOKED) ? ModItems.FIRE_CURED_TOBACCO : ModItems.DRIED_TOBACCO;
            popResource(level, pos, new ItemStack(drop, leaves));
        }
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }
}
