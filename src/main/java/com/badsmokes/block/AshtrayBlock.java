package com.badsmokes.block;

import com.badsmokes.component.ModComponents;
import com.badsmokes.habit.Habit;
import com.badsmokes.item.LitSmokeItem;
import com.badsmokes.item.ModItems;
import com.badsmokes.net.ModPackets;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A placed ashtray.
 *
 *   right-click with a lit smoke ........ stub it out; a butt of that kind
 *                                         (cigarette / premium / cigar /
 *                                         cuban) lands in the tray
 *   sneak + right-click with a lit smoke  rest it on the rim; it keeps
 *                                         smouldering and visibly burns down
 *   right-click empty-handed ............ pick the resting smoke back up,
 *                                         or tip the butts out
 *
 * The tray has four butt slots (b1..b4), each remembering what was stubbed
 * out there. A fifth butt pushes the oldest out.
 *
 * The lit-smoke interactions are also routed from WorldInteractions (a
 * UseBlockCallback), because vanilla skips the block entirely when you
 * sneak with an item in hand.
 */
public class AshtrayBlock extends Block {

    public static final MapCodec<AshtrayBlock> CODEC = simpleCodec(AshtrayBlock::new);

    public enum Kind implements StringRepresentable {
        NONE("none"), CIGARETTE("cigarette"), PREMIUM("premium"), CIGAR("cigar"), CUBAN("cuban");

        private final String name;
        Kind(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }

        boolean cigar() { return this == CIGAR || this == CUBAN; }

        LitSmokeItem litItem() {
            return (LitSmokeItem) switch (this) {
                case CIGARETTE -> ModItems.LIT_CIGARETTE;
                case PREMIUM -> ModItems.LIT_PREMIUM_CIGARETTE;
                case CIGAR -> ModItems.LIT_CIGAR;
                case CUBAN -> ModItems.LIT_CUBAN_CIGAR;
                default -> null;
            };
        }

        static Kind of(Item lit) {
            if (lit == ModItems.LIT_CIGARETTE) return CIGARETTE;
            if (lit == ModItems.LIT_PREMIUM_CIGARETTE) return PREMIUM;
            if (lit == ModItems.LIT_CIGAR) return CIGAR;
            if (lit == ModItems.LIT_CUBAN_CIGAR) return CUBAN;
            if (lit == ModItems.LIT_JOINT) return CIGARETTE;
            return NONE;
        }
    }

    public static final EnumProperty<Kind> B1 = EnumProperty.create("b1", Kind.class);
    public static final EnumProperty<Kind> B2 = EnumProperty.create("b2", Kind.class);
    public static final EnumProperty<Kind> B3 = EnumProperty.create("b3", Kind.class);
    public static final EnumProperty<Kind> B4 = EnumProperty.create("b4", Kind.class);
    private static final EnumProperty<Kind>[] SLOTS = slots();

    public static final EnumProperty<Kind> RESTING = EnumProperty.create("resting", Kind.class);
    /** Thirds of the resting smoke left (the model shortens with it). */
    public static final IntegerProperty LEFT = IntegerProperty.create("left", 1, 3);

    /** A resting smoke burns down a third every minute. */
    private static final int BURN_TICKS = 1200;

    /** Length of the stub-out gesture (== SmokingAnimState STUB_TRAY). */
    public static final int STUB_TICKS = 24;

    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 3, 13);

    @SuppressWarnings("unchecked")
    private static EnumProperty<Kind>[] slots() {
        return new EnumProperty[] { B1, B2, B3, B4 };
    }

    public AshtrayBlock(Properties properties) {
        super(properties);
        BlockState s = stateDefinition.any().setValue(RESTING, Kind.NONE).setValue(LEFT, 3);
        for (EnumProperty<Kind> p : SLOTS) s = s.setValue(p, Kind.NONE);
        registerDefaultState(s);
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(B1, B2, B3, B4, RESTING, LEFT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    // ── butts ───────────────────────────────────────────────────────────────

    private static boolean hasButts(BlockState s) {
        return s.getValue(B1) != Kind.NONE;
    }

    /** Drops a butt in the first free slot; a full tray loses its oldest. */
    private static BlockState addButt(BlockState s, Kind kind) {
        for (EnumProperty<Kind> p : SLOTS) {
            if (s.getValue(p) == Kind.NONE) return s.setValue(p, kind);
        }
        for (int i = 0; i < SLOTS.length - 1; i++) s = s.setValue(SLOTS[i], s.getValue(SLOTS[i + 1]));
        return s.setValue(SLOTS[SLOTS.length - 1], kind);
    }

    private static BlockState clearButts(BlockState s) {
        for (EnumProperty<Kind> p : SLOTS) s = s.setValue(p, Kind.NONE);
        return s;
    }

    // ── resting ─────────────────────────────────────────────────────────────

    private static int thirds(LitSmokeItem lit, int puffs) {
        return Math.max(1, Math.min(3, (int) Math.ceil(3.0 * puffs / lit.maxPuffs())));
    }

    private static int puffsFor(LitSmokeItem lit, int left) {
        return Math.max(1, Math.round(lit.maxPuffs() * left / 3f));
    }

    /** Lit smoke in hand. Returns PASS if it is not one. */
    public static InteractionResult useLit(BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof LitSmokeItem lit)) return InteractionResult.PASS;
        if (stack.getOrDefault(ModComponents.STUB_TICKS, 0) > 0) return InteractionResult.FAIL;

        if (com.badsmokes.net.KeyState.alt(player)) {
            if (lit.isHerb()) {
                BlockHelp.hint(player, "ashtray.no_rest_joint");
                return InteractionResult.FAIL;
            }
            if (state.getValue(RESTING) != Kind.NONE) {
                BlockHelp.hint(player, "ashtray.occupied");
                return InteractionResult.FAIL;
            }
            if (!level.isClientSide()) {
                level.setBlockAndUpdate(pos, state
                        .setValue(RESTING, Kind.of(lit))
                        .setValue(LEFT, thirds(lit, LitSmokeItem.getPuffs(stack))));
                player.setItemInHand(hand, ItemStack.EMPTY);
                level.scheduleTick(pos, state.getBlock(), BURN_TICKS);
                level.playSound(null, pos, SoundEvents.DECORATED_POT_INSERT, SoundSource.BLOCKS, 0.5f, 1.6f);
            }
            return InteractionResult.SUCCESS;
        }

        if (!level.isClientSide()) {
            level.setBlockAndUpdate(pos, addButt(state, Kind.of(lit)));
            // The smoke stays in hand while the arm presses it in and
            // grinds it out; SmokingTickHandler bins it when the timer ends.
            stack.set(ModComponents.IS_SMOKING, false);
            stack.set(ModComponents.SMOKE_TICKS, 0);
            stack.set(ModComponents.STUB_TICKS, STUB_TICKS);
            ModPackets.sendAction(player, hand, ModPackets.Action.STUB_TRAY, lit.isCigar());
            stubEffects((ServerLevel) level, pos);
            Habit.onFinished(player);
        }
        // CONSUME: no vanilla swing, the stub gesture owns the arm
        return InteractionResult.CONSUME;
    }

    /** A loose butt (picked up litter) dropped into the tray. */
    public static InteractionResult useButt(BlockState state, Level level, BlockPos pos,
                                            Player player, InteractionHand hand) {
        if (!level.isClientSide()) {
            player.getItemInHand(hand).consume(1, player);
            level.setBlockAndUpdate(pos, addButt(state, Kind.CIGARETTE));
            level.playSound(null, pos, SoundEvents.DECORATED_POT_INSERT, SoundSource.BLOCKS, 0.4f, 1.8f);
        }
        return InteractionResult.SUCCESS;
    }

    private static void stubEffects(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 1.7f);
        level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
                8, 0.08, 0.02, 0.08, 0.01);
        level.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
                4, 0.1, 0.02, 0.1, 0.0);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof LitSmokeItem) return useLit(state, level, pos, player, hand);
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        Kind resting = state.getValue(RESTING);
        if (resting != Kind.NONE) {
            if (!level.isClientSide()) {
                LitSmokeItem lit = resting.litItem();
                BlockHelp.give(player, level, pos, ModItems.litWithPuffs(lit, puffsFor(lit, state.getValue(LEFT))));
                level.setBlockAndUpdate(pos, state.setValue(RESTING, Kind.NONE).setValue(LEFT, 3));
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.4f);
            }
            return InteractionResult.SUCCESS;
        }
        if (hasButts(state)) {
            if (!level.isClientSide()) {
                level.setBlockAndUpdate(pos, clearButts(state));
                level.playSound(null, pos, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 0.5f, 1.4f);
                ((ServerLevel) level).sendParticles(ParticleTypes.WHITE_ASH,
                        pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, 12, 0.15, 0.05, 0.15, 0.0);
            }
            return InteractionResult.SUCCESS;
        }
        BlockHelp.hint(player, "ashtray.usage");
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Kind resting = state.getValue(RESTING);
        if (resting == Kind.NONE) return;
        int left = state.getValue(LEFT) - 1;
        if (left <= 0) {
            // burnt down to the filter: it drops into the tray as a butt
            level.setBlockAndUpdate(pos, addButt(state, resting).setValue(RESTING, Kind.NONE).setValue(LEFT, 3));
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.2f, 1.8f);
            return;
        }
        level.setBlockAndUpdate(pos, state.setValue(LEFT, left));
        level.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + 0.5, pos.getY() + 0.12, pos.getZ() + 0.5,
                3, 0.06, 0.0, 0.03, 0.0);
        level.scheduleTick(pos, this, BURN_TICKS);
    }

    /** World x (in pixels) of the lit end, per burn stage (see gen_ashtray.py). */
    private static double litEndX(Kind k, int left) {
        if (k.cigar()) return left == 3 ? 6.0 : left == 2 ? 7.8 : 9.6;
        return left == 3 ? 7.0 : left == 2 ? 8.56 : 10.1;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Kind resting = state.getValue(RESTING);
        if (resting == Kind.NONE || random.nextInt(3) != 0) return;
        double x = pos.getX() + litEndX(resting, state.getValue(LEFT)) / 16.0;
        double y = pos.getY() + (resting.cigar() ? 3.2 : 2.9) / 16.0;
        double z = pos.getZ() + 0.5;
        level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.012, 0);
        if (random.nextInt(10) == 0) {
            level.addParticle(ParticleTypes.WHITE_ASH, x, y, z, 0, -0.01, 0);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        Kind resting = state.getValue(RESTING);
        if (resting != Kind.NONE) {
            LitSmokeItem lit = resting.litItem();
            popResource(level, pos, ModItems.litWithPuffs(lit, puffsFor(lit, state.getValue(LEFT))));
        }
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }
}
