package com.badsmokes.component;

import com.badsmokes.BadSmokes;
import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * Data components that carry smoking state on ItemStacks.
 *
 * Anything the client needs for animation must be marked networkSynchronized —
 * vanilla sends those components to every tracking client automatically, which
 * is how other players' arms know to raise.
 */
public class ModComponents {

    public static final DataComponentType<Integer> PUFFS_LEFT = register("puffs_left",
            DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /** Ticks remaining in the current smoke cycle. */
    public static final DataComponentType<Integer> SMOKE_TICKS = register("smoke_ticks",
            DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /** Ticks left before an ashtray-stubbed item is destroyed. */
    public static final DataComponentType<Integer> STUB_TICKS = register("stub_ticks",
            DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    public static final DataComponentType<Boolean> IS_SMOKING = register("is_smoking",
            DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** Final puff taken — handler deletes the item after the animation ends. */
    public static final DataComponentType<Boolean> SPENT = register("spent",
            DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** Server-only cooldown stamp (level.getGameTime() of the last puff). */
    public static final DataComponentType<Long> LAST_PUFF = register("last_puff",
            DataComponentType.<Long>builder()
                    .persistent(Codec.LONG)
                    .build());

    /** Whether a cigarette is currently loaded into the cigarette holder. */
    public static final DataComponentType<Boolean> HOLDER_LOADED = register("holder_loaded",
            DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** Pipe: the packed bowl has been lit. */
    public static final DataComponentType<Boolean> PIPE_LIT = register("pipe_lit",
            DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** Pipe: packed with fire-cured tobacco (stronger, more puffs). */
    public static final DataComponentType<Boolean> PIPE_FINE = register("pipe_fine",
            DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** Cigar: the cap has been cut off with a Cigar Cutter (needed to light it). */
    public static final DataComponentType<Boolean> CUT = register("cut",
            DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** Slot machine + its key: the number that pairs them. */
    public static final DataComponentType<Integer> LOCK_ID = register("lock_id",
            DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    private static <T> DataComponentType<T> register(String name, DataComponentType<T> type) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, name), type);
    }

    public static void initialize() {
        // Triggers static init
    }
}
