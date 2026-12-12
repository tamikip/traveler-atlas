package com.tamikip.atlas;

import com.tamikip.atlas.data.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

public final class QuestPackets {
    private static AncientQuest read(RegistryFriendlyByteBuf b) { return new AncientQuest(b.readVarInt(), b.readInt(), b.readInt(), b.readInt(), b.readLong(), b.readVarInt()); }
    private static void write(RegistryFriendlyByteBuf b, AncientQuest q) {
        b.writeVarInt(q.stage()); b.writeInt(q.x()); b.writeInt(q.y()); b.writeInt(q.z()); b.writeLong(q.origin()); b.writeVarInt(q.progress());
    }
    public record Request(String id, boolean accept) implements CustomPacketPayload {
        public Request(boolean accept) { this(accept ? QuestDefinition.ANCIENT : "", accept); }
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, "quest_request_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = new StreamCodec<>() {
            public Request decode(RegistryFriendlyByteBuf b) { return new Request(b.readUtf(256), b.readBoolean()); }
            public void encode(RegistryFriendlyByteBuf b, Request p) { b.writeUtf(p.id, 256); b.writeBoolean(p.accept); }
        };
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record State(String id, AncientQuest quest, int notice) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, "quest_state_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = new StreamCodec<>() {
            public State decode(RegistryFriendlyByteBuf b) { return new State(b.readUtf(256), read(b), b.readVarInt()); }
            public void encode(RegistryFriendlyByteBuf b, State p) { b.writeUtf(p.id, 256); write(b, p.quest); b.writeVarInt(p.notice); }
        };
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Catalog(Map<String, QuestDefinition> definitions, Map<String, AncientQuest> states) implements CustomPacketPayload {
        public static final Type<Catalog> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, "quest_catalog"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Catalog> CODEC = new StreamCodec<>() {
            public Catalog decode(RegistryFriendlyByteBuf b) {
                int count = b.readVarInt(); if (count < 0 || count > 128) throw new IllegalArgumentException("Quest count");
                var definitions = new LinkedHashMap<String, QuestDefinition>(); var states = new HashMap<String, AncientQuest>();
                for (int i = 0; i < count; i++) {
                    String id = b.readUtf(256); definitions.put(id, QuestDefinition.parse(id, b.readUtf(16000))); states.put(id, read(b));
                }
                QuestDefinition.validate(definitions); return new Catalog(Map.copyOf(definitions), Map.copyOf(states));
            }
            public void encode(RegistryFriendlyByteBuf b, Catalog p) {
                b.writeVarInt(p.definitions.size());
                p.definitions.forEach((id, q) -> { b.writeUtf(id, 256); b.writeUtf(q.json(), 16000); write(b, p.states.getOrDefault(id, AncientQuest.EMPTY)); });
            }
        };
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
