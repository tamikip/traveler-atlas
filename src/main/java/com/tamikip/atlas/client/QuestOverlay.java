package com.tamikip.atlas.client;

import com.tamikip.atlas.data.QuestNotices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class QuestOverlay {
    private static final int[] SPARK_X = {-46, -24, 0, 25, 44}, SPARK_Y = {-71, -88, -100, -82, -64};
    static void render(GuiGraphics g, float partial) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) return;
        var tracked = QuestClient.tracked();
        if (tracked != null || NavigationClient.active() != null) tracker(g, tracked);
        NavigationClient.render(g);
        var notice = QuestClient.notices().current();
        if (notice != null) banner(g, notice, partial);
    }
    private static void tracker(GuiGraphics g, QuestScreen.Entry quest) {
        var mc = Minecraft.getInstance(); var font = mc.font;
        float scale = NavigationClient.hudScale();
        g.pose().pushPose(); g.pose().scale(scale, scale, 1);
        var bounds = NavigationClient.trackerBounds(); int x = bounds.x(), y = bounds.y();
        var target = quest == null ? NavigationClient.active() : NavigationClient.target(quest);
        for (int i = 0; i < bounds.w(); i++) g.fill(x + i, y, x + i + 1, y + bounds.h(), (65 * (bounds.w() - i) / bounds.w()) << 24);
        boolean commission = quest != null && quest.category() == 3;
        QuestArt.icon(g, commission ? 10 : 11, x - 1, y + 1, 19, commission ? 0xFFFFFFFF : QuestScreen.GOLD);
        Component text = quest == null ? Component.translatable("navigation.go", target.name()) : NavigationClient.objective(quest);
        String objective = font.plainSubstrByWidth(text.getString(), bounds.w() - 28);
        g.drawString(font, objective, x + 23, y + 3, 0xFFF2EEDB, true);
        g.fill(x + 23, y + 13, x + 23 + font.width(objective), y + 14, 0x77767560);
        String distance = font.plainSubstrByWidth(quest != null && StoryClient.isStory(quest) && target == null ? StoryClient.progress(quest).getString() : NavigationClient.distance(target).getString(), bounds.w() - 61);
        g.drawString(font, distance, x + 23, y + 19, QuestScreen.GOLD, true);
        var key = quest == null ? AtlasClient.OPEN.getTranslatedKeyMessage() : QuestClient.OPEN.getTranslatedKeyMessage();
        int keyX = x + bounds.w() - font.width(key) - 9;
        g.renderOutline(keyX - 4, y + 16, font.width(key) + 8, 15, 0x889FAAAA);
        g.drawString(font, key, keyX, y + 19, 0xFFD2D3C7, true);
        g.pose().popPose();
    }
    private static void banner(GuiGraphics g, QuestNotices.Notice notice, float partial) {
        var mc = Minecraft.getInstance(); var font = mc.font;
        float scale = Math.min(mc.getWindow().getGuiScaledWidth() / 800f, mc.getWindow().getGuiScaledHeight() / 360f);
        int screenW = Math.round(mc.getWindow().getGuiScaledWidth() / scale), screenH = Math.round(mc.getWindow().getGuiScaledHeight() / scale);
        float opacity = QuestClient.notices().alpha(partial);
        if (opacity <= .02f) return;
        int w = 294, h = 88, x = (screenW - w) / 2;
        int y = (screenH - h) / 2 - 6 + Math.round((1 - opacity) * 9), center = screenW / 2;
        int accent = notice.completed() ? 0xFFE5D39B : 0xFFB3EBF3;
        g.pose().pushPose(); g.pose().scale(scale, scale, 1);
        g.fillGradient(x + 7, y, x + w - 7, y + h, alpha(0xA5253F53, opacity), alpha(0x8C203448, opacity));
        g.fillGradient(x, y + 7, x + 7, y + h - 7, alpha(0xA5253F53, opacity), alpha(0x8C203448, opacity));
        g.fillGradient(x + w - 7, y + 7, x + w, y + h - 7, alpha(0xA5253F53, opacity), alpha(0x8C203448, opacity));
        frame(g, x, y, w, h, alpha(accent & 0xFFFFFF | 0x78000000, opacity));
        frame(g, x + 3, y + 3, w - 6, h - 6, alpha(accent & 0xFFFFFF | 0x2A000000, opacity));
        QuestArt.icon(g, 8, center - 31, y - 67, 62, alpha(accent, opacity));
        for (int i = 0; i < 5; i++) {
            int dx = SPARK_X[i], dy = SPARK_Y[i];
            float glint = .45f + .55f * (float) Math.pow(Math.sin((QuestClient.notices().age() + partial) * .065 + i), 2);
            QuestArt.icon(g, 13, center + dx - 5, y + dy, i == 2 ? 15 : 10, alpha(accent, opacity * glint));
        }
        var definition = StoryClient.definition(notice.questId());
        if (definition == null) { g.pose().popPose(); return; }
        Component chapter = StoryClient.text(definition.chapter());
        g.drawString(font, chapter, center - font.width(chapter) / 2, y + 13, alpha(accent, opacity), false);
        Component title = StoryClient.text(definition.title());
        String fit = font.plainSubstrByWidth(title.getString(), 185);
        g.pose().pushPose(); g.pose().translate(center, y + 29, 0); g.pose().scale(1.45f, 1.45f, 1);
        g.drawString(font, fit, -font.width(fit) / 2, 0, alpha(0xFFF4F7F3, opacity), false); g.pose().popPose();
        QuestArt.icon(g, 11, center - 8, y + 46, 16, alpha(accent, opacity * .65f));
        for (int i = 0; i < 60; i++) {
            int c = alpha(accent, opacity * .32f * (1 - i / 60f));
            g.fill(center - 18 - i, y + 54, center - 17 - i, y + 55, c);
            g.fill(center + 17 + i, y + 54, center + 18 + i, y + 55, c);
        }
        Component state = Component.translatable(notice.completed() ? "quest.presentation.completed" : "quest.presentation.started");
        g.drawString(font, state, center - font.width(state) / 2, y + 67, alpha(accent, opacity), false);
        g.pose().popPose();
    }
    private static int alpha(int color, float opacity) { return color & 0xFFFFFF | Math.round((color >>> 24) * opacity) << 24; }
    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 7, y, x + w - 7, y + 1, color); g.fill(x + 7, y + h - 1, x + w - 7, y + h, color);
        g.fill(x, y + 7, x + 1, y + h - 7, color); g.fill(x + w - 1, y + 7, x + w, y + h - 7, color);
        for (int i = 0; i < 7; i++) {
            g.fill(x + i, y + 7 - i, x + i + 1, y + 8 - i, color);
            g.fill(x + w - i - 1, y + 7 - i, x + w - i, y + 8 - i, color);
            g.fill(x + i, y + h - 8 + i, x + i + 1, y + h - 7 + i, color);
            g.fill(x + w - i - 1, y + h - 8 + i, x + w - i, y + h - 7 + i, color);
        }
    }
}
