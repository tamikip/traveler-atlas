package com.tamikip.atlas.client;

import com.mojang.math.Axis;
import com.tamikip.atlas.data.NavigationMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector4f;
import java.util.*;

public final class NavigationClient {
    public record Target(String dimension, long waypoint, String name, int x, int z, double y) {
        public Target(String dimension, long waypoint, String name, int x, int z) { this(dimension, waypoint, name, x, z, Double.NaN); }
    }
    private static final Map<String, Target> QUEST_TARGETS = new HashMap<>();
    private static Target active;
    private static NavigationMath.Indicator indicator;
    public static Target active() { return active; }
    public static Target target(QuestScreen.Entry quest) { return QUEST_TARGETS.get(quest.id()); }
    public static void bind(Target target) {
        var quest = QuestClient.tracked(); if (quest == null || StoryClient.isStory(quest)) return;
        QUEST_TARGETS.put(quest.id(), target); active = target; indicator = null;
    }
    static void assign(QuestScreen.Entry quest, Target target) {
        if (target == null) QUEST_TARGETS.remove(quest.id()); else QUEST_TARGETS.put(quest.id(), target);
        if (QuestClient.tracked() != null && QuestClient.tracked().id().equals(quest.id())) { active = target; indicator = null; }
    }
    public static void follow(Target target) { QuestClient.clearTracking(); active = target; indicator = null; }
    public static void select(QuestScreen.Entry quest) { active = quest == null ? null : target(quest); indicator = null; }
    public static void stop() { active = null; indicator = null; }
    public static void reset() { stop(); QUEST_TARGETS.clear(); }
    public static boolean sameDimension(Target target) {
        var level = Minecraft.getInstance().level;
        return level != null && target != null && target.dimension().equals(level.dimension().location().toString());
    }
    public static Component distance(Target target) {
        var player = Minecraft.getInstance().player;
        if (target == null || player == null) return Component.translatable("navigation.choose");
        if (!sameDimension(target)) return Component.translatable("navigation.dimension", Names.dimension(target.dimension()));
        double distance = NavigationMath.distance(player.getX(), player.getZ(), target.x() + .5, target.z() + .5);
        if (Double.isFinite(target.y())) {
            double vertical = target.y() - player.getY();
            distance = Math.hypot(distance, vertical);
        }
        return distance <= 4 ? Component.translatable("navigation.arrived") : Component.literal(Math.round(distance) + " m");
    }
    public static Component objective(QuestScreen.Entry quest) {
        if (StoryClient.isStory(quest)) return quest.objective();
        var target = target(quest);
        return target == null ? quest.objective() : Component.translatable("navigation.go", target.name());
    }
    public static NavigationMath.Box trackerBounds() {
        var window = Minecraft.getInstance().getWindow();
        float scale = hudScale(); var map = MinimapBounds.read();
        if (map != null) map = new NavigationMath.Box(Math.round(map.x() / scale), Math.round(map.y() / scale), Math.round(map.w() / scale), Math.round(map.h() / scale));
        return NavigationMath.tracker(Math.round(window.getGuiScaledWidth() / scale), Math.round(window.getGuiScaledHeight() / scale), map);
    }
    public static float hudScale() { return (float) (2 / Minecraft.getInstance().getWindow().getGuiScale()); }
    private static int bottomInset() { return Math.max(64, Math.round(60 / hudScale() + 36)); }
    private static Target refresh(Target target) {
        if (target == null || target.waypoint() == 0 || !sameDimension(target) || AtlasClient.waypoints() == null) return target;
        for (var point : AtlasClient.waypoints().points()) if (point.id() == target.waypoint())
            return new Target(target.dimension(), point.id(), point.name(), point.x(), point.z());
        return null;
    }
    public static void tick() {
        if (Minecraft.getInstance().level == null) return;
        AtlasClient.ensureSession();
        QUEST_TARGETS.replaceAll((id, target) -> refresh(target)); QUEST_TARGETS.values().removeIf(Objects::isNull);
        Target next = refresh(active);
        if (!Objects.equals(active, next)) { active = next; indicator = null; }
    }
    static void project(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        indicator = null; if (!sameDimension(active)) return;
        var camera = event.getCamera().getPosition();
        var data = AtlasClient.data(); var cell = data == null ? null : data.cell(active.x(), active.z());
        double y = Double.isFinite(active.y()) ? active.y() + 1 : cell == null || cell.isVoid() ? camera.y : cell.height() + 2;
        var clip = new Vector4f((float) (active.x() + .5 - camera.x), (float) (y - camera.y), (float) (active.z() + .5 - camera.z), 1);
        clip.mul(event.getModelViewMatrix()).mul(event.getProjectionMatrix());
        var window = Minecraft.getInstance().getWindow();
        indicator = NavigationMath.project(clip.x, clip.y, clip.w, Math.round(window.getGuiScaledWidth() / hudScale()), Math.round(window.getGuiScaledHeight() / hudScale()), bottomInset());
    }
    static void render(GuiGraphics g) {
        if (indicator == null || !sameDimension(active)) return;
        var mc = Minecraft.getInstance(); var font = mc.font; int color = QuestScreen.GOLD;
        int x = (int) indicator.x(), y = (int) indicator.y();
        var hud = trackerBounds(); var marker = new NavigationMath.Box(x - 26, y - 14, 52, 43);
        var minimap = MinimapBounds.read();
        float scale = hudScale();
        int screenW = Math.round(mc.getWindow().getGuiScaledWidth() / scale), screenH = Math.round(mc.getWindow().getGuiScaledHeight() / scale);
        if (minimap != null) minimap = new NavigationMath.Box(Math.round(minimap.x() / scale), Math.round(minimap.y() / scale), Math.round(minimap.w() / scale), Math.round(minimap.h() / scale));
        if (marker.overlaps(hud) || minimap != null && marker.overlaps(minimap)) y = Math.max(hud.y() + hud.h() + 24, minimap == null ? 0 : minimap.y() + minimap.h() + 24);
        y = Math.min(y, screenH - bottomInset());
        g.pose().pushPose(); g.pose().scale(scale, scale, 1);
        g.pose().pushPose(); g.pose().translate(x, y, 0);
        QuestArt.icon(g, 15, -12, -12, 24, 0xB5223044);
        if (indicator.edge()) {
            g.pose().pushPose(); g.pose().mulPose(Axis.ZP.rotation((float) indicator.angle()));
            for (int i = 0; i < 8; i++) g.fill(8 - i, -i, 9 - i, i + 1, color);
            g.pose().popPose();
        } else QuestArt.icon(g, 11, -11, -11, 22, color);
        g.pose().popPose();
        String label = font.plainSubstrByWidth(active.name(), 100);
        int labelX = Math.clamp(x - font.width(label) / 2, 4, screenW - font.width(label) - 4);
        g.drawString(font, label, labelX, y + 16, 0xFFF0ECD9, true);
        var distance = distance(active);
        int distanceX = Math.clamp(x - font.width(distance) / 2, 4, screenW - font.width(distance) - 4);
        g.drawString(font, distance, distanceX, y + 27, color, true);
        g.pose().popPose();
    }
}
