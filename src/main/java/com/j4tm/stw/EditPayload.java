package com.j4tm.stw;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record EditPayload(int action, int index, String item) implements CustomPacketPayload {
    public static final Type<EditPayload> TYPE = new Type<>(STW.id("edit"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EditPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, EditPayload::action,
                    ByteBufCodecs.VAR_INT, EditPayload::index,
                    ByteBufCodecs.STRING_UTF8, EditPayload::item,
                    EditPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}