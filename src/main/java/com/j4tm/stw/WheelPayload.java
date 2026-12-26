package com.j4tm.stw;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public record WheelPayload(List<ItemStack> rewards, int winner) implements CustomPacketPayload {
    public static final Type<WheelPayload> TYPE = new Type<>(STW.id("wheel"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WheelPayload> CODEC =
            StreamCodec.composite(
                    ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list()), WheelPayload::rewards,
                    ByteBufCodecs.VAR_INT, WheelPayload::winner,
                    WheelPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}