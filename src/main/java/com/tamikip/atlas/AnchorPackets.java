package com.tamikip.atlas;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

public final class AnchorPackets {
    public record Anchor(UUID id, String name, String dimension, int x, int y, int z) {}
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, name));
    }
    public record Request(boolean teleport, UUID target) implements CustomPacketPayload {
        public static final Type<Request> TYPE = AnchorPackets.type("anchor_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = new StreamCodec<>() {
            public Request decode(RegistryFriendlyByteBuf b) { return new Request(b.readBoolean(), b.readUUID()); }
            public void encode(RegistryFriendlyByteBuf b, Request p) { b.writeBoolean(p.teleport); b.writeUUID(p.target); }
        };
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Snapshot(boolean supported, boolean quick, boolean stone, List<Anchor> anchors) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = AnchorPackets.type("anchors");
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = new StreamCodec<>() {
            public Snapshot decode(RegistryFriendlyByteBuf b) {
                boolean supported = b.readBoolean(), quick = b.readBoolean(), stone = b.readBoolean();
                int count = b.readVarInt();
                if (count < 0 || count > 1024) throw new IllegalArgumentException("Too many anchors");
                var entries = new ArrayList<Anchor>(count);
                for (int i = 0; i < count; i++) entries.add(new Anchor(b.readUUID(), b.readUtf(128), b.readUtf(256), b.readInt(), b.readInt(), b.readInt()));
                return new Snapshot(supported, quick, stone, List.copyOf(entries));
            }
            public void encode(RegistryFriendlyByteBuf b, Snapshot p) {
                b.writeBoolean(p.supported); b.writeBoolean(p.quick); b.writeBoolean(p.stone); b.writeVarInt(p.anchors.size());
                for (var a : p.anchors) {
                    b.writeUUID(a.id); b.writeUtf(a.name, 128); b.writeUtf(a.dimension, 256);
                    b.writeInt(a.x); b.writeInt(a.y); b.writeInt(a.z);
                }
            }
        };
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Result(boolean success, Component message) implements CustomPacketPayload {
        public static final Type<Result> TYPE = AnchorPackets.type("anchor_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, Result> CODEC = new StreamCodec<>() {
            public Result decode(RegistryFriendlyByteBuf b) { return new Result(b.readBoolean(), ComponentSerialization.STREAM_CODEC.decode(b)); }
            public void encode(RegistryFriendlyByteBuf b, Result p) { b.writeBoolean(p.success); ComponentSerialization.STREAM_CODEC.encode(b, p.message); }
        };
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
