package com.tamikip.atlas.client;

import com.tamikip.atlas.data.WaypointData;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class WaypointScreen extends Screen {
    private final AtlasScreen parent;
    private final WaypointData store;
    private final long id;
    private final int x, z;
    private final String initial;
    private EditBox name;
    private Component error;
    private boolean returning;
    public WaypointScreen(AtlasScreen parent, long id, String name, int x, int z) {
        super(Component.translatable(id == 0 ? "atlas.waypoint.add" : "atlas.waypoint.edit"));
        this.parent = parent; this.id = id; initial = name; this.x = x; this.z = z; store = AtlasClient.waypoints();
    }
    @Override protected void init() {
        parent.resize(minecraft, width, height);
        int left = (width - 236) / 2, top = (height - 152) / 2;
        String value = name == null ? initial : name.getValue();
        name = new AtlasUi.InkEditBox(font, left + 31, top + 64, 174, 14, Component.translatable("atlas.waypoint.name"));
        name.setMaxLength(64); name.setBordered(false); name.setTextColor(AtlasUi.INK); name.setTextShadow(false); name.setValue(value);
        addRenderableWidget(name); setInitialFocus(name);
        addRenderableWidget(new AtlasUi.Control(left + 128, top + 105, 88, 25, Component.translatable("gui.done"), null, false, b -> save()));
        addRenderableWidget(new AtlasUi.Control(left + 20, top + 105, 88, 25, Component.translatable(id == 0 ? "gui.cancel" : "atlas.waypoint.delete"), null, false,
            b -> { if (id == 0) onClose(); else try { store.remove(id); onClose(); } catch (java.io.UncheckedIOException e) { error = Component.translatable("atlas.save_failed"); } }));
    }
    private void save() {
        if (name.getValue().isBlank()) { error = Component.translatable("atlas.waypoint.name"); return; }
        try { store.put(id, name.getValue(), x, z); onClose(); }
        catch (java.io.UncheckedIOException e) { error = Component.translatable("atlas.save_failed"); }
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        parent.render(g, -1, -1, partialTick); g.pose().pushPose(); g.pose().translate(0, 0, 500);
        g.fill(0, 0, width, height, 0x77142B36);
        AtlasUi.prepare(); int left = (width - 236) / 2, top = (height - 152) / 2;
        AtlasUi.panel(g, left, top, 236, 152);
        g.drawString(font, title, left + 22, top + 19, AtlasUi.INK, false);
        g.drawString(font, "X " + x + "   Z " + z, left + 22, top + 37, AtlasUi.MUTED, false);
        AtlasUi.sprite(g, AtlasUi.Sprite.BAR, left + 14, top + 53, 208, 30);
        if (error != null) g.drawString(font, error, left + 22, top + 88, 0xFFA14935, false);
        super.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { save(); return true; }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float partialTick) {}
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { if (!returning) parent.finishWaypoint(false); }
    @Override public void onClose() { returning = true; parent.finishWaypoint(true); minecraft.setScreen(parent); }
}
