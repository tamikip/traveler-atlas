package com.tamikip.atlas.client;

import com.mojang.math.Axis;
import com.tamikip.atlas.*;
import com.tamikip.atlas.data.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid = TravelerAtlas.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RegionArrivalClient {
    private static final RegionArrival NOTICE = new RegionArrival();
    private static AtlasData current;
    @SubscribeEvent public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, "region_arrival"),
            (g, time) -> render(g, time.getGameTimeDeltaPartialTick(false)));
        NeoForge.EVENT_BUS.addListener(RegionArrivalClient::tick);
        NeoForge.EVENT_BUS.addListener(RegionArrivalClient::logout);
    }
    public static RegionArrival notice() { return NOTICE; }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { current = null; NOTICE.clear(); }
    private static boolean visible() {
        var mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null && mc.screen == null && !mc.options.hideGui && !mc.isPaused() && QuestClient.notices().current() == null;
    }
    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        AtlasClient.ensureSession(); var data = AtlasClient.data();
        if (!AtlasConfig.REGION_ARRIVAL.get() || data == null || data.regions() == null) { current = null; NOTICE.clear(); return; }
        if (current != data) { current = data; NOTICE.clear(); }
        if (!mc.isPaused()) NOTICE.tick(data.regions().id(mc.player.getBlockX(), mc.player.getBlockZ()), visible());
    }
    private static void render(GuiGraphics g, float partial) {
        if (!visible() || !AtlasConfig.REGION_ARRIVAL.get() || NOTICE.current() == null) return;
        var mc = Minecraft.getInstance(); var font = mc.font;
        if (current != AtlasClient.data() || !AtlasClient.dimension().equals(mc.level.dimension().location().toString())) return;
        float opacity = NOTICE.alpha(partial); if (opacity <= .04f) return;
        float scale = Math.min(g.guiWidth() / 800f, g.guiHeight() / 450f);
        float width = g.guiWidth() / scale, height = g.guiHeight() / scale;
        int ink = color(0xFFF6DF, opacity), gold = color(0xE4D8AD, opacity * .9f);
        g.pose().pushPose(); g.pose().scale(scale, scale, 1);
        g.pose().translate(width / 2, height * .44f + (1 - opacity) * 5, 0);
        diamond(g, 0, -40, 9, gold); diamond(g, 0, -40, 4, ink);
        g.fill(-1, -61, 1, -53, gold); g.fill(-1, -27, 1, -19, gold);
        for (int side : new int[]{-1, 1}) {
            line(g, side, 24, -41, 80, -40, gold); diamond(g, side * 89, -40, 2, gold);
            line(g, side, 27, 34, 73, 35, gold); line(g, side, 71, 26, 73, 35, gold);
            line(g, side, 61, 26, 73, 28, gold); line(g, side, 61, 26, 63, 31, gold);
            line(g, side, 33, 40, 52, 41, gold); diamond(g, side * 16, 34, 2, gold);
        }
        diamond(g, 0, 34, 4, ink);
        String title = font.plainSubstrByWidth(Names.region(NOTICE.current()).getString(), Math.round((width - 80) / 1.5f));
        float titleScale = Math.min(3.4f, (width - 80) / Math.max(1, font.width(title)));
        g.pose().pushPose(); g.pose().scale(titleScale, titleScale, 1);
        g.drawString(font, title, -font.width(title) / 2, -4, ink, true);
        g.pose().popPose(); g.pose().popPose();
    }
    private static int color(int rgb, float alpha) { return rgb | Math.round(alpha * 255) << 24; }
    private static void line(GuiGraphics g, int side, int x, int y, int right, int bottom, int color) {
        g.fill(side > 0 ? x : -right, y, side > 0 ? right : -x, bottom, color);
    }
    private static void diamond(GuiGraphics g, int x, int y, int radius, int color) {
        g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().mulPose(Axis.ZP.rotationDegrees(45));
        g.renderOutline(-radius, -radius, radius * 2, radius * 2, color); g.pose().popPose();
    }
}
