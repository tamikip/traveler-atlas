package com.tamikip.atlas;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class AnchorService {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final class Session { int sync = -100, request = -100; boolean pending; }
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { SESSIONS.remove(event.getEntity().getUUID()); }
    public static void handle(ServerPlayer player, AnchorPackets.Request request) {
        if (!player.connection.hasChannel(AnchorPackets.Snapshot.TYPE) || !player.connection.hasChannel(AnchorPackets.Result.TYPE)) return;
        var session = SESSIONS.computeIfAbsent(player.getUUID(), ignored -> new Session());
        int tick = player.server.getTickCount();
        if (!request.teleport()) {
            if (tick - session.sync < 10) return;
            session.sync = tick; sync(player); return;
        }
        if (session.pending || tick - session.request < 5) { result(player, false, Component.translatable("atlas.anchor.busy")); return; }
        session.request = tick;
        if (!ModList.get().isLoaded("waystones")) { result(player, false, Component.translatable("atlas.anchor.unsupported")); return; }
        session.pending = true;
        try {
            WaystonesCompat.teleport(player, request.target()).whenComplete((answer, error) -> player.server.execute(() -> {
                session.pending = false;
                if (player.hasDisconnected()) return;
                if (error != null) {
                    org.slf4j.LoggerFactory.getLogger(TravelerAtlas.ID).warn("Atlas teleport failed", error);
                    result(player, false, Component.translatable("atlas.anchor.failed"));
                } else result(player, answer.success(), answer.message());
                sync(player);
            }));
        } catch (RuntimeException error) {
            session.pending = false;
            org.slf4j.LoggerFactory.getLogger(TravelerAtlas.ID).warn("Atlas teleport failed", error);
            result(player, false, Component.translatable("atlas.anchor.failed"));
        }
    }
    private static void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, ModList.get().isLoaded("waystones") ? WaystonesCompat.snapshot(player)
            : new AnchorPackets.Snapshot(false, false, false, List.of()));
    }
    private static void result(ServerPlayer player, boolean success, Component message) {
        PacketDistributor.sendToPlayer(player, new AnchorPackets.Result(success, message));
    }
}
