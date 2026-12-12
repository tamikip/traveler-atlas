package com.tamikip.atlas.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import org.joml.Quaternionf;
import java.util.*;

public final class QuestScreen extends Screen {
    public static final int GOLD = 0xFFD8C58C;
    private static final int WHITE = 0xFFF0EFE8, MUTED = 0xFFADB8C2, INK = 0xFF303947;
    private static final int[] COLORS = {GOLD, 0xFFDED9C6, 0xFFDDD9C9, 0xFFC7B1E3};
    private static final int[] GROUP_ORDER = {0, 3, 1, 2};
    public record Entry(String id, int category, int number, Item icon) {
        public Component title() { var q = StoryClient.definition(id); return q == null ? Component.literal(id) : StoryClient.text(q.title()); }
        public Component objective() { var q = StoryClient.definition(id); return q == null ? Component.empty() : StoryClient.text(q.objective()); }
    }
    public static List<Entry> PREVIEW = List.of();
    private static List<Entry> ENTRIES = List.of();
    public static List<Entry> entries() { return ENTRIES; }
    public static Entry find(String id) { return ENTRIES.stream().filter(q -> q.id().equals(id)).findFirst().orElse(null); }
    public static void install(List<Entry> entries) { ENTRIES = List.copyOf(entries); PREVIEW = entries.stream().filter(q -> !StoryClient.isStory(q)).toList(); }
    private record Row(int category, Entry quest) {}
    private final boolean[] collapsed = new boolean[4];
    private int category = -1, offset, maxOffset, detailOffset, maxDetailOffset;
    private String selected = "traveler_atlas:ancient_city";
    private float uiScale = 1;
    private int listX, listWidth, listTop, listBottom, detailX, detailWidth, detailTop, bodyTop, bodyBottom, rewardTop;
    private int rowHeight, groupHeight;
    private Button track;

    public QuestScreen() { super(Component.translatable("quest.title")); }
    public Entry selected() { return find(selected); }
    public void refreshState() { rebuildWidgets(); }
    private boolean isTracked() { return QuestClient.tracked() != null && QuestClient.tracked().id().equals(selected); }
    private List<Row> rows() {
        var rows = new ArrayList<Row>();
        for (int i : GROUP_ORDER) {
            if (category != -1 && category != i) continue;
            final int group = i; if (ENTRIES.stream().noneMatch(q -> q.category() == group)) continue;
            rows.add(new Row(i, null));
            if (!collapsed[i]) for (var q : ENTRIES) if (q.category() == i) rows.add(new Row(i, q));
        }
        return rows;
    }
    private int height(Row row) { return row.quest() == null ? groupHeight : rowHeight; }
    @Override protected void init() {
        if (selected() == null) selected = ENTRIES.isEmpty() ? "" : ENTRIES.getFirst().id();
        uiScale = Math.min(minecraft.getWindow().getGuiScaledWidth() / 800f, minecraft.getWindow().getGuiScaledHeight() / 360f);
        width = Math.round(minecraft.getWindow().getGuiScaledWidth() / uiScale);
        height = Math.round(minecraft.getWindow().getGuiScaledHeight() / uiScale);
        listX = 84; listWidth = 264;
        listTop = 52; listBottom = height - 66;
        detailX = 376; detailWidth = width - detailX - 48;
        detailTop = 48;
        rewardTop = Math.max(206, (int) (height * .685f));
        bodyTop = detailTop + 54; bodyBottom = rewardTop - 18;
        rowHeight = height < 410 ? 36 : 40; groupHeight = 22;
        detailOffset = maxDetailOffset = 0;
        for (int i = -1; i < 4; i++) {
            final int tab = i;
            var label = Component.translatable(i < 0 ? "quest.category.all" : "quest.category." + i);
            var button = addRenderableWidget(new QuestButton(37, 59 + (i + 1) * 43,
                35, 35, label, () -> {
                    category = tab; offset = 0;
                    if (tab >= 0) {
                        collapsed[tab] = false;
                        selected = ENTRIES.stream().filter(q -> q.category() == tab).findFirst().map(Entry::id).orElse(selected);
                    }
                    rebuildWidgets();
                }) {
                @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                    boolean active = category == tab;
                    if (active) {
                        QuestArt.pill(g, -18, getY() + 3, getX() + width + 18, height - 6, 0xFFF0EDDC);
                        diamond(g, getX() + width + 3, getY() + height / 2, 3, 0xFFF0EDDC, true);
                    } else QuestArt.icon(g, 15, getX() + 3, getY() + 3, 29, isHoveredOrFocused() ? 0xA4505D71 : 0x80324054);
                    QuestArt.icon(g, tab < 0 ? 0 : tab + 1, getX() + 4, getY() + 4, 27, active ? 0xFF374359 : 0xFFE6E3D2);
                }
            });
            button.setTooltip(Tooltip.create(label));
        }
        addRenderableWidget(new QuestButton(width - 64, 10, 28, 28, Component.translatable("gui.back"), this::onClose) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                QuestArt.icon(g, 6, getX(), getY(), 28, isHoveredOrFocused() ? 0xFFFFFFFF : 0xEFFFFFFF);
            }
        });
        var rows = rows();
        int used = 0; maxOffset = rows.size();
        while (maxOffset > 0 && used + height(rows.get(maxOffset - 1)) <= listBottom - listTop) used += height(rows.get(--maxOffset));
        offset = Math.clamp(offset, 0, maxOffset);
        int y = listTop;
        for (int i = offset; i < rows.size(); i++) {
            var row = rows.get(i); int h = height(row);
            if (y + h > listBottom) break;
            if (row.quest() == null) addGroup(row.category(), y);
            else addQuest(row.quest(), y);
            y += h;
        }
        int buttonWidth = 152;
        if (selected() == null) return;
        boolean localGoal = StoryClient.isStory(selected()) && !StoryClient.definition(selected).goal().navigable();
        var mapButton = addRenderableWidget(new QuestButton(width - 48 - buttonWidth - 150, height - 47, 138, 29,
            Component.translatable(localGoal ? isTracked() ? "quest.untrack" : "quest.track" : StoryClient.isStory(selected()) ? "quest.ancient.map" : "navigation.pick"), () -> {
                if (localGoal) { QuestClient.track(selected()); rebuildWidgets(); return; }
                if (!isTracked()) QuestClient.track(selected());
                var map = new AtlasScreen(); var target = NavigationClient.target(selected());
                if (NavigationClient.sameDimension(target)) { map.view.x = target.x(); map.view.z = target.z(); }
                minecraft.setScreen(map);
            }) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                QuestArt.pill(g, getX(), getY(), width, height, isHoveredOrFocused() ? 0xA86B7787 : 0x80434F60);
                g.drawCenteredString(font, getMessage(), getX() + width / 2, getY() + 10, WHITE);
            }
        });
        mapButton.active = !StoryClient.isStory(selected()) || StoryClient.state(selected).stage() == com.tamikip.atlas.data.AncientQuest.ACTIVE;
        track = addRenderableWidget(new QuestButton(width - 48 - buttonWidth, height - 47, buttonWidth, 29,
            Component.translatable(StoryClient.isStory(selected()) ? StoryClient.action(selected()) : isTracked() ? "quest.untrack" : "quest.track"), () -> {
                if (StoryClient.isStory(selected()) && (StoryClient.state(selected).stage() != com.tamikip.atlas.data.AncientQuest.ACTIVE || StoryClient.definition(selected).goal().submission())) StoryClient.request(selected, true);
                else QuestClient.track(selected());
                rebuildWidgets();
            }) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                if (isFocused()) QuestArt.pill(g, getX() - 2, getY() - 2, width + 4, height + 4, 0xA8D8C58C);
                QuestArt.pill(g, getX(), getY(), width, height, isHoveredOrFocused() ? 0xFFF9F6E7 : 0xF2ECE9D8);
                QuestArt.icon(g, 11, getX() + 11, getY() + 5, 19, 0xFF7C8390);
                g.drawString(font, getMessage(), getX() + (width - font.width(getMessage())) / 2 + 9, getY() + 10, INK, false);
            }
        });
        if (StoryClient.isStory(selected())) track.active = StoryClient.supported() && StoryClient.unlocked(selected()) && StoryClient.state(selected).stage() != com.tamikip.atlas.data.AncientQuest.SEARCHING && StoryClient.state(selected).stage() != com.tamikip.atlas.data.AncientQuest.COMPLETE;
    }
    private void addGroup(int group, int y) {
        addRenderableWidget(new QuestButton(listX, y, listWidth, groupHeight - 3, Component.translatable("quest.group." + group), () -> {
            collapsed[group] = !collapsed[group]; rebuildWidgets();
        }) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                int color = COLORS[group];
                if (isHoveredOrFocused()) fade(g, getX(), getY() + 2, width, height - 3, 0xFFFFFF, 24);
                g.fill(getX(), getY(), getX() + width, getY() + 1, 0x28D9D5BC);
                QuestArt.icon(g, group == 3 ? 3 : group + 1, getX() + 3, getY() + 3, 15, color);
                drawFit(g, Component.translatable("quest.category." + group), getX() + 22, getY() + (height - 8) / 2, width - 43, color);
                chevron(g, getX() + width - 11, getY() + height / 2, collapsed[group], color);
            }
        });
    }
    private void addQuest(Entry q, int y) {
        addRenderableWidget(new QuestButton(listX + 3, y, listWidth - 3, rowHeight - 4, q.title(), () -> {
            selected = q.id(); rebuildWidgets();
        }) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float tick) {
                boolean active = selected.equals(q.id());
                g.fill(getX(), getY(), getX() + width, getY() + height,
                    active ? 0xF5ECE8D8 : isHoveredOrFocused() ? 0xAF43526A : 0x98313B50);
                if (active) {
                    g.renderOutline(getX() + 2, getY() + 2, width - 4, height - 4, 0xFFB9B3A0);
                    clip(g, getX() + 2, getY() + 2, getX() + width - 2, getY() + height - 2);
                    QuestArt.icon(g, 12, getX() + width - 105, getY() - 25, 100, 0x55FFFCED);
                    QuestArt.icon(g, 12, getX() + width - 60, getY() - 25, 100, 0x35FFFFFF);
                    g.disableScissor();
                    for (int i = 0; i < 7; i++) g.fill(getX() - 8 + i / 2, getY() + height / 2 - 3 + i, getX() - 2, getY() + height / 2 - 2 + i, WHITE);
                } else if (isFocused()) g.renderOutline(getX(), getY(), width, height, GOLD);
                if (q.category() == 0 && !active) QuestArt.icon(g, 8, getX() + width - 44, getY() - 3, 43, 0x25D8C58C);
                drawFit(g, q.title(), getX() + 10, getY() + 7, width - 44, active ? INK : q.category() == 0 ? GOLD : WHITE);
                drawFit(g, NavigationClient.target(q) == null ? StoryClient.isStory(q) ? Component.translatable(StoryClient.action(q)) : Component.translatable(q.category() == 0 ? "quest.sample.tag" : "quest.distance.placeholder", q.number()) : NavigationClient.distance(NavigationClient.target(q)), getX() + 10, getY() + height - 11,
                    width - 45, active ? 0xFF858A89 : 0xFFB5BCBF);
                if (q.category() == 3) QuestArt.icon(g, active ? 10 : 9, getX() + width - 35, getY() + (height - 28) / 2, 28, 0xFFFFFFFF);
                else if (q.category() != 0 || active) QuestArt.icon(g, q.category() == 2 ? 13 : 7, getX() + width - 29, getY() + (height - 21) / 2, 21, active ? 0xFF8B8776 : 0xFFA5A89C);
                if (QuestClient.tracked() != null && QuestClient.tracked().id().equals(q.id()))
                    g.fill(getX(), getY() + 2, getX() + 2, getY() + height - 2, GOLD);
            }
        });
    }
    @Override public void render(GuiGraphics g, int mx, int my, float tick) {
        g.flush(); renderBlurredBackground(tick);
        mx = Math.round(mx / uiScale); my = Math.round(my / uiScale);
        g.pose().pushPose(); g.pose().scale(uiScale, uiScale, 1);
        g.fillGradient(0, 0, width, height, 0xBA292B45, 0x79547677);
        g.fill(36, 0, 73, height, 0x4537465E);
        g.fill(36, 0, 37, height, 0x65B8B4A2); g.fill(72, 0, 73, height, 0x65B8B4A2);
        QuestArt.icon(g, 8, -58, -24, 120, 0x18292D49);
        QuestArt.icon(g, 8, -20, height - 138, 145, 0x14333F56);
        QuestArt.icon(g, 5, 43, 7, 24, GOLD);
        drawFit(g, Component.translatable("quest.in_progress"), listX, 21, listWidth, GOLD);
        g.fill(listX + 5, 40, listX + listWidth - 9, 44, 0x484E5A71);
        g.fill(listX + 12, 41, listX + listWidth - 15, 45, 0x355E6B81);
        int separator = listX + listWidth + 5;
        g.fill(separator, listTop, separator + 1, listBottom, 0x30D5DDDC);
        if (maxOffset > 0) {
            int bar = Math.max(18, (listBottom - listTop) / (maxOffset + 1));
            int sy = listTop + (listBottom - listTop - bar) * offset / maxOffset;
            g.fill(separator - 1, sy, separator + 1, sy + bar, 0xB5D2CEB8);
        }
        var q = selected();
        if (q == null) {
            drawFit(g, Component.translatable(StoryClient.supported() ? "quest.empty" : "quest.ancient.unsupported"), detailX, detailTop, detailWidth, WHITE);
            super.render(g, mx, my, tick); g.pose().popPose(); return;
        }
        g.pose().pushPose(); g.pose().translate(detailX, detailTop, 0); g.pose().scale(1.3f, 1.3f, 1);
        drawFit(g, q.title(), 0, 0, (int) (detailWidth / 1.3f), WHITE); g.pose().popPose();
        QuestArt.icon(g, 7, detailX - 2, detailTop + 19, 11, GOLD);
        var destination = NavigationClient.target(q);
        drawFit(g, destination == null ? StoryClient.text(StoryClient.definition(q.id()).location()) : Component.literal(destination.name()).append(" · ").append(NavigationClient.distance(destination)), detailX + 12, detailTop + 19, detailWidth - 12, GOLD);
        g.fill(detailX - 8, detailTop + 39, detailX + detailWidth, detailTop + 40, 0x35D2D6CF);
        QuestArt.icon(g, 3, detailX - 15, detailTop + 33, 14, 0x607F8293);
        QuestArt.icon(g, 3, detailX + detailWidth - 9, detailTop + 32, 16, 0x607F8293);
        clip(g, detailX, bodyTop, detailX + detailWidth, bodyBottom);
        int y = bodyTop - detailOffset;
        g.fill(detailX, y, detailX + detailWidth, y + 23, 0x65313B53);
        QuestArt.icon(g, 15, detailX + 6, y + 5, 13, 0x8044546D);
        for (int i = 0; i < 5; i++) g.fill(detailX + 11, y + 8 + i, detailX + 15 - Math.abs(i - 2), y + 9 + i, GOLD);
        drawFit(g, NavigationClient.objective(q), detailX + 24, y + 7, detailWidth - 30, WHITE);
        y = wrap(g, StoryClient.description(q), detailX, y + 33, detailWidth - 4, 0xFFE1E1D8);
        maxDetailOffset = Math.max(0, y + detailOffset - bodyBottom);
        detailOffset = Math.min(detailOffset, maxDetailOffset);
        g.disableScissor();
        if (maxDetailOffset > 0) {
            int visible = bodyBottom - bodyTop;
            int bar = Math.max(8, visible * visible / (visible + maxDetailOffset));
            int sy = bodyTop + (visible - bar) * detailOffset / maxDetailOffset;
            g.fill(detailX + detailWidth + 4, sy, detailX + detailWidth + 5, sy + bar, 0xA8B8C0C1);
        }
        rewards(g, mx, my);
        QuestArt.icon(g, 15, 40, height - 51, 29, 0xFFECE9D8);
        QuestArt.icon(g, 13, 44, height - 47, 21, 0xFF697387);
        drawFit(g, Component.translatable("quest.footer"), listX + 4, height - 33, listWidth, 0xC8D8DAD1);
        super.render(g, mx, my, tick);
        g.pose().popPose();
    }
    private void clip(GuiGraphics g, int left, int top, int right, int bottom) {
        g.enableScissor((int) Math.ceil(left * uiScale), (int) Math.ceil(top * uiScale),
            (int) Math.floor(right * uiScale), (int) Math.floor(bottom * uiScale));
    }
    private void rewards(GuiGraphics g, int mx, int my) {
        var definition = StoryClient.definition(selected);
        if (definition.rewards().isEmpty()) {
            drawFit(g, Component.translatable(StoryClient.isStory(selected()) ? "quest.ancient.progress" : "quest.preview"), detailX, rewardTop, detailWidth, WHITE);
            QuestArt.icon(g, 11, detailX, rewardTop + 22, 24, GOLD);
            drawFit(g, selected().objective(), detailX + 34, rewardTop + 24, detailWidth - 34, GOLD);
            if (StoryClient.isStory(selected())) drawFit(g, StoryClient.progress(selected()).copy().append(definition.experience() > 0 ? "  ·  XP +" + definition.experience() : ""), detailX + 34, rewardTop + 41, detailWidth - 34, WHITE);
            return;
        }
        drawFit(g, Component.translatable("quest.rewards.actual").append("  ").append(StoryClient.progress(selected())).append(definition.experience() > 0 ? "  ·  XP +" + definition.experience() : ""), detailX, rewardTop, detailWidth, WHITE);
        int size = Math.min(41, (detailWidth - 35) / definition.rewards().size());
        int y = rewardTop + 17;
        for (int i = 0; i < definition.rewards().size(); i++) {
            var reward = definition.rewards().get(i);
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(reward.item()));
            int x = detailX + i * (size + 7), color = i == 0 ? 0xB09055 : i < 3 ? 0x647D86 : 0x706291;
            g.fillGradient(x, y, x + size, y + size + 1, color | 0xBE000000, color | 0x88000000);
            g.fill(x, y + size - 9, x + size, y + size + 1, 0x76434A56);
            int icon = Math.min(29, size - 10);
            g.pose().pushPose(); g.pose().translate(x + (size - icon) / 2f, y + 3, 0);
            g.pose().scale(icon / 16f, icon / 16f, 1);
            g.renderItem(new ItemStack(item), 0, 0); g.pose().popPose();
            g.drawCenteredString(font, String.valueOf(reward.count()), x + size / 2, y + size - 7, WHITE);
            if (mx >= x && mx < x + size && my >= y && my < y + size + 1)
                setTooltipForNextRenderPass(item.getDescription().copy().append(" × " + reward.count()));
        }
    }
    private void drawFit(GuiGraphics g, Component text, int x, int y, int w, int color) {
        String value = text.getString();
        if (font.width(value) > w) value = font.plainSubstrByWidth(value, Math.max(0, w - font.width("…"))) + "…";
        g.drawString(font, value, x, y, color, false);
    }
    private int wrap(GuiGraphics g, Component text, int x, int y, int w, int color) {
        for (var line : font.split(text, Math.max(20, w))) { g.drawString(font, line, x, y, color, false); y += 13; }
        return y;
    }
    private static void fade(GuiGraphics g, int x, int y, int w, int h, int color, int alpha) {
        for (int i = 0; i < 24; i++) g.fill(x + w * i / 24, y, x + w * (i + 1) / 24, y + h,
            (color & 0xFFFFFF) | (alpha * (24 - i) / 24) << 24);
    }
    private static void diamond(GuiGraphics g, int x, int y, int radius, int color, boolean solid) {
        g.pose().pushPose(); g.pose().translate(x, y, 0);
        g.pose().mulPose(new Quaternionf().rotationZ((float) Math.PI / 4));
        if (solid) g.fill(-radius, -radius, radius, radius, color);
        else g.renderOutline(-radius, -radius, radius * 2, radius * 2, color);
        g.pose().popPose();
    }
    private static void chevron(GuiGraphics g, int x, int y, boolean closed, int color) {
        for (int i = 0; i < 4; i++) {
            int dy = closed ? i - 2 : 2 - i;
            g.fill(x - 4 + i, y + dy, x - 3 + i, y + dy + 1, color);
            g.fill(x + 3 - i, y + dy, x + 4 - i, y + dy + 1, color);
        }
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        x /= uiScale; y /= uiScale;
        if (x >= detailX && x < detailX + detailWidth && y >= bodyTop && y < bodyBottom) {
            detailOffset = Math.clamp(detailOffset - (int) (vertical * 26), 0, maxDetailOffset); return true;
        }
        if (x >= listX && x < detailX && y >= listTop && y < listBottom) {
            offset = Math.clamp(offset - (int) vertical, 0, maxOffset); rebuildWidgets(); return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }
    @Override public void mouseMoved(double x, double y) { super.mouseMoved(x / uiScale, y / uiScale); }
    @Override public boolean mouseClicked(double x, double y, int button) { return super.mouseClicked(x / uiScale, y / uiScale, button); }
    @Override public boolean mouseReleased(double x, double y, int button) { return super.mouseReleased(x / uiScale, y / uiScale, button); }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(x / uiScale, y / uiScale, button, dx / uiScale, dy / uiScale);
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (QuestClient.OPEN.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float tick) {}
    @Override public boolean isPauseScreen() { return false; }
    private abstract static class QuestButton extends Button {
        QuestButton(int x, int y, int w, int h, Component text, Runnable action) {
            super(x, y, w, h, text, b -> action.run(), DEFAULT_NARRATION);
        }
    }
}
