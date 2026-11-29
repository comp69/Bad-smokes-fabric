package com.badsmokes.block.entity;

import com.badsmokes.block.SlotMachineBlock;
import com.badsmokes.component.ModComponents;
import com.badsmokes.habit.ModAdvancements;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The slot machine's insides.
 *
 *   slots 0-26 ... prizes the owner stocked (any item, from any mod)
 *   slots 27-35 .. the takings: every coin / ingot / gem paid in lands here
 *
 * NOT a Container itself, on purpose: hoppers would otherwise empty the
 * prizes and the takings. The storage menu goes through {@link #storage()},
 * which only the key holder can open (SlotMachineBlock).
 *
 * Credits: paying adds spins (more valuable = more spins). They belong to
 * whoever paid, so nobody can walk up and play your spins.
 */
public class SlotMachineBlockEntity extends BlockEntity {

    public static final int PRIZES = 27, BANK = 9, SIZE = PRIZES + BANK;
    public static final int MAX_CREDITS = 999;

    // spin timeline (ticks)
    private static final int LEVER_BACK = 6;
    private static final int[] STOP = {16, 24, 32};
    private static final int RESOLVE = 38;

    // odds per spin
    private static final float JACKPOT = 0.03f;   // 3 of a kind: a whole prize stack
    private static final float SMALL = 0.20f;     // a pair: one prize item

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private int lockId;
    private int credits;
    private UUID creditOwner;

    // spin in progress (not saved: an interrupted spin just stops)
    private int spin = -1;
    private final int[] result = new int[3];
    private int outcome;                  // 0 lose, 1 pair, 2 jackpot
    private UUID spinner;

    public SlotMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SLOT_MACHINE, pos, state);
    }

    // ── currency ─────────────────────────────────────────────────────────────

    /** Spins one of this item buys (0 = not accepted). Blocks count nine times over. */
    public static int value(ItemStack s) {
        if (s.is(Items.COPPER_INGOT)) return 1;
        if (s.is(Items.IRON_INGOT)) return 2;
        if (s.is(Items.GOLD_INGOT)) return 3;
        if (s.is(Items.EMERALD)) return 4;
        if (s.is(Items.DIAMOND)) return 8;
        if (s.is(Items.NETHERITE_INGOT)) return 32;
        if (s.is(Items.COPPER_BLOCK.weathering().pick(net.minecraft.world.level.block.WeatheringCopper.WeatherState.UNAFFECTED))) return 9;
        if (s.is(Items.IRON_BLOCK)) return 18;
        if (s.is(Items.GOLD_BLOCK)) return 27;
        if (s.is(Items.EMERALD_BLOCK)) return 36;
        if (s.is(Items.DIAMOND_BLOCK)) return 72;
        if (s.is(Items.NETHERITE_BLOCK)) return 288;
        return 0;
    }

    public int lockId() { return lockId; }
    public void setLockId(int id) {
        lockId = id;
        setChanged();
        // clients need the number too: breaking is checked on both sides
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }
    public int credits() { return credits; }
    public boolean spinning() { return spin >= 0; }

    public boolean creditsBelongTo(Player p) {
        return credits <= 0 || creditOwner == null || creditOwner.equals(p.getUUID());
    }

    public boolean hasPrizes() {
        for (int i = 0; i < PRIZES; i++) if (!items.get(i).isEmpty()) return true;
        return false;
    }

    /**
     * Puts {@code count} of the payment into the takings. Returns how many
     * actually fit (0 = the takings are full).
     */
    public int bank(ItemStack pay, int count, Player payer) {
        int left = count;
        for (int i = PRIZES; i < SIZE && left > 0; i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) {
                int n = Math.min(left, pay.getMaxStackSize());
                items.set(i, pay.copyWithCount(n));
                left -= n;
            } else if (ItemStack.isSameItemSameComponents(s, pay)) {
                int n = Math.min(left, s.getMaxStackSize() - s.getCount());
                s.grow(n);
                left -= n;
            }
        }
        int paid = count - left;
        if (paid > 0) {
            credits = Math.min(MAX_CREDITS, credits + paid * value(pay));
            creditOwner = payer.getUUID();
            setChanged();
        }
        return paid;
    }

    // ── spinning ─────────────────────────────────────────────────────────────

    /** Pull the lever: spends one credit and starts the reels. */
    public void pull(ServerPlayer player) {
        if (spin >= 0 || credits <= 0) return;
        credits--;
        if (credits == 0) creditOwner = null;
        spinner = player.getUUID();
        RandomSource r = player.getRandom();
        float roll = r.nextFloat();
        int sym = SlotMachineBlock.SYMBOLS;
        if (roll < JACKPOT) {
            outcome = 2;
            int s = r.nextInt(sym);
            result[0] = result[1] = result[2] = s;
        } else if (roll < JACKPOT + SMALL) {
            outcome = 1;
            int pair = r.nextInt(sym);
            int other = (pair + 1 + r.nextInt(sym - 1)) % sym;
            int odd = r.nextInt(3);
            for (int i = 0; i < 3; i++) result[i] = i == odd ? other : pair;
        } else {
            outcome = 0;
            // three different symbols (often two "almost" lining up)
            result[0] = r.nextInt(sym);
            result[1] = (result[0] + 1 + r.nextInt(sym - 1)) % sym;
            do { result[2] = r.nextInt(sym); } while (result[2] == result[0] || result[2] == result[1]);
        }
        spin = 0;
        setChanged();
        Level level = getLevel();
        level.setBlock(worldPosition, getBlockState().setValue(SlotMachineBlock.LEVER, true)
                .setValue(SlotMachineBlock.SPINNING, true), 3);
        level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7f, 0.7f);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SlotMachineBlockEntity be) {
        if (be.spin < 0) return;
        int t = ++be.spin;
        BlockState s = state;
        RandomSource r = level.getRandom();
        if (t == LEVER_BACK) s = s.setValue(SlotMachineBlock.LEVER, false);
        for (int i = 0; i < 3; i++) {
            var reel = SlotMachineBlock.REELS[i];
            if (t < STOP[i] && t % 2 == 0) {
                s = s.setValue(reel, (s.getValue(reel) + 1 + r.nextInt(2)) % SlotMachineBlock.SYMBOLS);
            } else if (t == STOP[i]) {
                s = s.setValue(reel, be.result[i]);
                level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.6f, 0.8f + i * 0.15f);
            }
        }
        if (t % 4 == 0 && t < STOP[2]) {
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 0.25f, 1.6f + r.nextFloat() * 0.3f);
        }
        if (t >= RESOLVE) {
            s = s.setValue(SlotMachineBlock.SPINNING, false);
            be.spin = -1;
            be.resolve((ServerLevel) level, pos, state.getValue(SlotMachineBlock.FACING));
        }
        if (s != state) level.setBlock(pos, s, 3);
    }

    private void resolve(ServerLevel level, BlockPos pos, Direction face) {
        ServerPlayer player = spinner == null ? null : level.getServer().getPlayerList().getPlayer(spinner);
        if (outcome == 0) {
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.5f, 0.6f);
            if (player != null) say(player, "slot.lose", ChatFormatting.GRAY, credits);
            return;
        }
        List<Integer> stocked = new ArrayList<>();
        for (int i = 0; i < PRIZES; i++) if (!items.get(i).isEmpty()) stocked.add(i);
        if (stocked.isEmpty()) {
            if (player != null) say(player, "slot.empty_win", ChatFormatting.GOLD, credits);
            return;
        }
        int slot = stocked.get(level.getRandom().nextInt(stocked.size()));
        ItemStack prize = outcome == 2 ? items.get(slot).copy() : items.get(slot).split(1);
        if (outcome == 2) items.set(slot, ItemStack.EMPTY);
        setChanged();
        eject(level, pos, face, prize);
        Vec3 c = Vec3.atCenterOf(pos);
        if (outcome == 2) {
            level.playSound(null, pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.9f, 1.2f);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y + 0.4, c.z, 16, 0.4, 0.4, 0.4, 0.05);
            level.sendParticles(ParticleTypes.FIREWORK, c.x, c.y + 0.6, c.z, 12, 0.2, 0.2, 0.2, 0.08);
            if (player != null) {
                say(player, "slot.jackpot", ChatFormatting.GOLD, prize.getCount(), prize.getHoverName());
                ModAdvancements.award(player, "jackpot");
            }
        } else {
            level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.7f, 1.3f);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y + 0.4, c.z, 5, 0.3, 0.3, 0.3, 0.02);
            if (player != null) say(player, "slot.win", ChatFormatting.GREEN, prize.getHoverName(), credits);
        }
    }

    private static void eject(ServerLevel level, BlockPos pos, Direction face, ItemStack stack) {
        Vec3 out = Vec3.atBottomCenterOf(pos).add(face.getStepX() * 0.62, 0.15, face.getStepZ() * 0.62);
        ItemEntity e = new ItemEntity(level, out.x, out.y, out.z, stack,
                face.getStepX() * 0.10, 0.12, face.getStepZ() * 0.10);
        e.setDefaultPickUpDelay();
        level.addFreshEntity(e);
        level.playSound(null, pos, SoundEvents.DISPENSER_DISPENSE, SoundSource.BLOCKS, 0.6f, 1.2f);
    }

    private static void say(ServerPlayer p, String key, ChatFormatting color, Object... args) {
        p.sendOverlayMessage(Component.translatable("message.badsmokes." + key, args).withStyle(color));
    }

    // ── storage menu view ────────────────────────────────────────────────────

    /** A Container view of the 36 slots, only for the key holder's menu. */
    public Container storage() {
        SlotMachineBlockEntity be = this;
        return new Container() {
            @Override public int getContainerSize() { return SIZE; }
            @Override public boolean isEmpty() {
                for (ItemStack s : items) if (!s.isEmpty()) return false;
                return true;
            }
            @Override public ItemStack getItem(int i) { return items.get(i); }
            @Override public ItemStack removeItem(int i, int n) {
                ItemStack s = ContainerHelper.removeItem(items, i, n);
                if (!s.isEmpty()) be.setChanged();
                return s;
            }
            @Override public ItemStack removeItemNoUpdate(int i) { return ContainerHelper.takeItem(items, i); }
            @Override public void setItem(int i, ItemStack s) { items.set(i, s); be.setChanged(); }
            @Override public void setChanged() { be.setChanged(); }
            @Override public boolean stillValid(Player p) {
                return !be.isRemoved() && be.getLevel() != null
                        && be.getLevel().getBlockEntity(be.worldPosition) == be
                        && !be.getBlockState().getValue(SlotMachineBlock.LOCKED)
                        && p.distanceToSqr(Vec3.atCenterOf(be.worldPosition)) <= 64;
            }
            @Override public void clearContent() { items.clear(); be.setChanged(); }
        };
    }

    public NonNullList<ItemStack> items() { return items; }

    /** Broken (only possible with the key): prizes and takings spill out. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) net.minecraft.world.Containers.dropContents(level, pos, items);
    }

    // ── saving ───────────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
        out.putInt("lock_id", lockId);
        out.putInt("credits", credits);
        if (creditOwner != null) out.store("credit_owner", UUIDUtil.CODEC, creditOwner);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items.clear();
        ContainerHelper.loadAllItems(in, items);
        lockId = in.getIntOr("lock_id", 0);
        credits = in.getIntOr("credits", 0);
        creditOwner = in.read("credit_owner", UUIDUtil.CODEC).orElse(null);
    }

    /**
     * Only the key number goes to clients (not the prizes or the takings):
     * the client needs it to let the key holder mine the machine at all.
     */
    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putInt("lock_id", lockId);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    // the key number travels with the machine item when it is broken
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder b) {
        super.collectImplicitComponents(b);
        if (lockId != 0) b.set(ModComponents.LOCK_ID, lockId);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter g) {
        super.applyImplicitComponents(g);
        lockId = g.getOrDefault(ModComponents.LOCK_ID, 0);
    }
}
