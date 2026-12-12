package com.tamikip.atlas;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RealmLayoutPayload(String world, String dimension, RealmBridge.Layout layout) implements CustomPacketPayload {
    public static final Type<RealmLayoutPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, "realm_layout"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RealmLayoutPayload> CODEC = new StreamCodec<>() {
        @Override public RealmLayoutPayload decode(RegistryFriendlyByteBuf b) {
            String world = b.readUtf(64), dimension = b.readUtf(256);
            return new RealmLayoutPayload(world, dimension, b.readBoolean() ? new RealmBridge.Layout(b.readLong(), b.readVarInt(), b.readUtf(128)) : null);
        }
        @Override public void encode(RegistryFriendlyByteBuf b, RealmLayoutPayload p) {
            b.writeUtf(p.world, 64); b.writeUtf(p.dimension, 256); b.writeBoolean(p.layout != null);
            if (p.layout != null) { b.writeLong(p.layout.seed()); b.writeVarInt(p.layout.version()); b.writeUtf(p.layout.modVersion(), 128); }
        }
    };
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
