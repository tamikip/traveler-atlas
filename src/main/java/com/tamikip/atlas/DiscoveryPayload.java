package com.tamikip.atlas;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DiscoveryPayload(String world, String dimension, String structure, int x, int y, int z) implements CustomPacketPayload {
    public static final Type<DiscoveryPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, "discovery"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DiscoveryPayload> CODEC = new StreamCodec<>() {
        @Override public DiscoveryPayload decode(RegistryFriendlyByteBuf buffer) {
            return new DiscoveryPayload(buffer.readUtf(64), buffer.readUtf(256), buffer.readUtf(256), buffer.readInt(), buffer.readInt(), buffer.readInt());
        }
        @Override public void encode(RegistryFriendlyByteBuf buffer, DiscoveryPayload packet) {
            buffer.writeUtf(packet.world, 64); buffer.writeUtf(packet.dimension, 256); buffer.writeUtf(packet.structure, 256);
            buffer.writeInt(packet.x); buffer.writeInt(packet.y); buffer.writeInt(packet.z);
        }
    };
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
