package com.j4tm.stw;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public record EditorPayload(String wheel, List<ItemStack> stacks, List<Integer> weights, ItemStack cost,
                            int costAmount, int minutes, boolean unsaved,
                            List<Boolean> effects)
        implements CustomPacketPayload {
    public static final Type<EditorPayload> TYPE = new Type<>(STW.id("editor"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EditorPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, EditorPayload::wheel,
                    ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list()), EditorPayload::stacks,
                    ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), EditorPayload::weights,
                    ItemStack.STREAM_CODEC, EditorPayload::cost,
                    ByteBufCodecs.VAR_INT, EditorPayload::costAmount,
                    ByteBufCodecs.VAR_INT, EditorPayload::minutes,
                    ByteBufCodecs.BOOL, EditorPayload::unsaved,
                    ByteBufCodecs.BOOL.apply(ByteBufCodecs.list()), EditorPayload::effects,
                    EditorPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}