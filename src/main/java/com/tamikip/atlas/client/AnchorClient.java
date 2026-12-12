package com.tamikip.atlas.client;

import com.tamikip.atlas.AnchorPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class AnchorClient {
    private static final AnchorPackets.Snapshot EMPTY = new AnchorPackets.Snapshot(false, false, false, List.of());
    private static AnchorPackets.Snapshot state = EMPTY;
    private static UUID pending;
    private static Component message;
    private static int ticks;
    public static AnchorPackets.Snapshot state() { return state; }
    public static boolean pending() { return pending != null; }
    public static Component message() { return message; }
    public static void reset() { state = EMPTY; pending = null; message = null; ticks = 0; }
    public static void receive(AnchorPackets.Snapshot packet) { if (!packet.equals(state)) state = packet; }
    public static void receive(AnchorPackets.Result packet) {
        pending = null; message = packet.message();
        var mc = Minecraft.getInstance();
        if (packet.success()) {
            mc.gui.setOverlayMessage(packet.message(), false);
            if (mc.screen instanceof AtlasScreen) mc.setScreen(null);
        }
    }
    public static void tick() { if (++ticks % 20 == 0 && Minecraft.getInstance().screen instanceof AtlasScreen) refresh(); }
    public static void refresh() {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(AnchorPackets.Request.TYPE))
            PacketDistributor.sendToServer(new AnchorPackets.Request(false, new UUID(0, 0)));
    }
    public static void select() { if (!pending()) message = null; }
    public static void teleport(UUID id) {
        if (pending() || !state.supported() || !(state.quick() || state.stone())) return;
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null || !connection.hasChannel(AnchorPackets.Request.TYPE)) return;
        pending = id; message = null;
        PacketDistributor.sendToServer(new AnchorPackets.Request(true, id));
    }
}
