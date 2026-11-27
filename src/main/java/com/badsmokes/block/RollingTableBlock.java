package com.badsmokes.block;

import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.item.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Roll your own, on a table (also the Tobacconist villager's workstation).
 *
 *   Cigarettes: Rolling Paper + 1 tobacco + Filter  -> 4 Cigarettes
 *               (Fire-Cured Tobacco instead -> 3 Premium Cigarettes)
 *   Joints:     Rolling Paper + Ground Cannabis + Filter -> 2 Joints
 *   Cigars:     Cigar Wrapper + 2 tobacco            -> 2 Cigars
 *               (all Fire-Cured -> 3 Cigars)
 *
 * Put the pieces down with right-click (they show up on the mat), then
 * right-click with an empty hand three times to roll it up. Sneak +
 * empty hand takes everything back. Anything missing is spelled out in the
 * action bar, so it never just silently does nothing.
 */
public class RollingTableBlock extends Block {

    public static final MapCodec<RollingTableBlock> CODEC = simpleCodec(RollingTableBlock::new);

    public enum Base implements StringRepresentable {
        NONE("none"), PAPER("paper"), WRAPPER("wrapper");
        private final String name;
        Base(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Base> BASE = EnumProperty.create("base", Base.class);
    public static final IntegerProperty TOBACCO = IntegerProperty.create("tobacco", 0, 2);
    /** Every pinch of tobacco on the mat so far was fire-cured. */
    public static final BooleanProperty FINE = BooleanProperty.create("fine");
    public static final BooleanProperty FILTER = BooleanProperty.create("filter");
    /** 0 flat, 1 half rolled, 2 rolled — the next roll finishes it. */
    public static final IntegerProperty ROLL = IntegerProperty.create("roll", 0, 2);
    /** The filling on the paper is ground cannabis: rolls joints. */
    public static final BooleanProperty HERB = BooleanProperty.create("herb");

    public RollingTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(BASE, Base.NONE).setValue(TOBACCO, 0).setValue(FINE, false)
                .setValue(FILTER, false).setValue(ROLL, 0).setValue(HERB, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, BASE, TOBACCO, FINE, FILTER, ROLL, HERB);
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

    private static int tobaccoNeeded(Base base) {
        return base == Base.PAPER ? 1 : base == Base.WRAPPER ? 2 : 0;
    }

    private static boolean complete(BlockState s) {
        Base base = s.getValue(BASE);
        if (base == Base.NONE) return false;
        if (s.getValue(TOBACCO) < tobaccoNeeded(base)) return false;
        return base != Base.PAPER || s.getValue(FILTER);
    }

    // ── Putting things down ──────────────────────────────────────────────────

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        boolean paper = stack.is(ModItems.ROLLING_PAPER);
        boolean wrapper = stack.is(ModItems.CIGAR_WRAPPER);
        boolean fineLeaf = stack.is(ModItems.FIRE_CURED_TOBACCO);
        boolean herb = stack.is(ModItems.GROUND_CANNABIS);
        boolean tobacco = fineLeaf || herb || stack.is(ModItems.DRIED_TOBACCO);
        boolean filter = stack.is(ModItems.FILTER);

        if (!paper && !wrapper && !tobacco && !filter) {
            return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        }

        Base base = state.getValue(BASE);
        if (state.getValue(ROLL) > 0) {
            BlockHelp.hint(player, "table.rolling");
            return InteractionResult.SUCCESS;
        }

        BlockState next = null;
        if (paper || wrapper) {
            if (base != Base.NONE) {
                BlockHelp.hint(player, "table.occupied");
            } else {
                next = state.setValue(BASE, paper ? Base.PAPER : Base.WRAPPER);
            }
        } else if (tobacco) {
            int have = state.getValue(TOBACCO);
            if (base == Base.NONE) {
                BlockHelp.hint(player, "table.base_first");
            } else if (herb && base != Base.PAPER) {
                BlockHelp.hint(player, "table.herb_paper");
            } else if (have > 0 && state.getValue(HERB) != herb) {
                BlockHelp.hint(player, "table.no_mixing");
            } else if (have >= tobaccoNeeded(base)) {
                BlockHelp.hint(player, "table.enough_tobacco");
            } else {
                boolean fine = !herb && (have == 0 ? fineLeaf : state.getValue(FINE) && fineLeaf);
                next = state.setValue(TOBACCO, have + 1).setValue(FINE, fine).setValue(HERB, herb);
            }
        } else {
            if (base == Base.WRAPPER) {
                BlockHelp.hint(player, "table.no_filter_cigar");
            } else if (base == Base.NONE) {
                BlockHelp.hint(player, "table.base_first");
            } else if (state.getValue(FILTER)) {
                BlockHelp.hint(player, "table.has_filter");
            } else {
                next = state.setValue(FILTER, true);
            }
        }

        if (next != null && !level.isClientSide()) {
            stack.consume(1, player);
            level.setBlockAndUpdate(pos, next);
            level.playSound(null, pos, tobacco ? SoundEvents.AZALEA_LEAVES_PLACE : SoundEvents.BOOK_PAGE_TURN,
                    SoundSource.BLOCKS, 0.7f, 1.3f);
            if (complete(next)) BlockHelp.hint(player, "table.ready");
            else BlockHelp.hint(player, "table.need", missing(next));
        }
        return InteractionResult.SUCCESS;
    }

    // ── Rolling ──────────────────────────────────────────────────────────────

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        Base base = state.getValue(BASE);

        if (com.badsmokes.net.KeyState.alt(player)) {
            if (base == Base.NONE) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                for (ItemStack s : contents(state)) BlockHelp.give(player, level, pos, s);
                level.setBlockAndUpdate(pos, cleared(state));
                level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.6f, 0.8f);
            }
            return InteractionResult.SUCCESS;
        }

        if (base == Base.NONE) {
            BlockHelp.hint(player, "table.start");
            return InteractionResult.SUCCESS;
        }
        if (!complete(state)) {
            BlockHelp.hint(player, "table.need", missing(state));
            return InteractionResult.SUCCESS;
        }

        if (!level.isClientSide()) {
            ServerLevel sl = (ServerLevel) level;
            int roll = state.getValue(ROLL);
            com.badsmokes.net.ModPackets.sendAction(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    com.badsmokes.net.ModPackets.Action.ROLL, state.getValue(BASE) == Base.WRAPPER);
            Item crumbs = state.getValue(HERB) ? ModItems.GROUND_CANNABIS
                    : state.getValue(FINE) ? ModItems.FIRE_CURED_TOBACCO : ModItems.DRIED_TOBACCO;
            sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, crumbs),
                    pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 5, 0.12, 0.02, 0.12, 0.02);

            if (roll < 2) {
                level.setBlockAndUpdate(pos, state.setValue(ROLL, roll + 1));
                level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.8f,
                        0.9f + roll * 0.2f);
            } else {
                ItemStack result = result(state);
                BlockHelp.give(player, level, pos, result);
                level.setBlockAndUpdate(pos, cleared(state));
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1.2f);
                BlockHelp.hint(player, "table.done", result.getCount(), result.getHoverName());
                ModAdvancements.award(player, "hand_rolled");
            }
        }
        // CONSUME: no vanilla swing, both hands play the rolling gesture
        return InteractionResult.CONSUME;
    }

    private static ItemStack result(BlockState s) {
        boolean fine = s.getValue(FINE);
        if (s.getValue(HERB)) return new ItemStack(ModItems.JOINT, 2);
        if (s.getValue(BASE) == Base.PAPER) {
            return fine ? new ItemStack(ModItems.PREMIUM_CIGARETTE, 3) : new ItemStack(ModItems.CIGARETTE, 4);
        }
        return new ItemStack(ModItems.CIGAR, fine ? 3 : 2);
    }

    /** "1 Dried Tobacco, a Filter" style list of what's still missing. */
    private static Component missing(BlockState s) {
        Base base = s.getValue(BASE);
        int need = tobaccoNeeded(base) - s.getValue(TOBACCO);
        Component out = null;
        if (need > 0) {
            out = Component.translatable("message.badsmokes.table.n_tobacco", need);
        }
        if (base == Base.PAPER && !s.getValue(FILTER)) {
            Component f = Component.translatable("item.badsmokes.filter");
            out = out == null ? f : Component.empty().append(out).append(" + ").append(f);
        }
        return out == null ? Component.empty() : out;
    }

    private static ItemStack[] contents(BlockState s) {
        Base base = s.getValue(BASE);
        Item tobacco = s.getValue(HERB) ? ModItems.GROUND_CANNABIS
                : s.getValue(FINE) ? ModItems.FIRE_CURED_TOBACCO : ModItems.DRIED_TOBACCO;
        return new ItemStack[]{
                base == Base.PAPER ? new ItemStack(ModItems.ROLLING_PAPER)
                        : base == Base.WRAPPER ? new ItemStack(ModItems.CIGAR_WRAPPER) : ItemStack.EMPTY,
                s.getValue(TOBACCO) > 0 ? new ItemStack(tobacco, s.getValue(TOBACCO)) : ItemStack.EMPTY,
                s.getValue(FILTER) ? new ItemStack(ModItems.FILTER) : ItemStack.EMPTY
        };
    }

    private static BlockState cleared(BlockState s) {
        return s.setValue(BASE, Base.NONE).setValue(TOBACCO, 0).setValue(FINE, false)
                .setValue(FILTER, false).setValue(ROLL, 0).setValue(HERB, false);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        for (ItemStack s : contents(state)) {
            if (!s.isEmpty()) popResource(level, pos, s);
        }
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }
}
