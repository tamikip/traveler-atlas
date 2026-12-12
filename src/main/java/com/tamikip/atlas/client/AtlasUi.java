package com.tamikip.atlas.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

public final class AtlasUi {
    public static final int INK = 0xFF34372B, MUTED = 0xFF78725B, PAPER = 0xFFF6EED8;
    private static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "textures/gui/adventure.png");
    private static final ResourceLocation ANCHOR = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "textures/gui/teleport_anchor_map.png");
    public enum Sprite {
        TITLE(24,112,338,180), BAR(373,155,294,91), PANEL(682,53,278,274), ROUND(1023,127,169,169),
        COMPASS(38,370,303,312), NORTH(414,373,173,297), ZOOM(720,347,101,347), COORDS(881,470,339,111),
        SEARCH(76,731,201,203), BOOK(364,749,230,170), TARGET(656,719,223,220), CLOSE(982,743,187,186),
        DIMENSION(74,972,213,214), HOME(399,966,172,231), PLAYER(685,967,171,232), LANDMARK(988,969,183,195);
        final int u, v, w, h;
        Sprite(int u, int v, int w, int h) { this.u = u; this.v = v; this.w = w; this.h = h; }
    }
    public static void prepare() {
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        Minecraft.getInstance().getTextureManager().getTexture(ATLAS).setFilter(true, false);
    }
    public static void sprite(GuiGraphics g, Sprite sprite, int x, int y, int w, int h) {
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        g.blit(ATLAS, x, y, w, h, sprite.u, sprite.v, sprite.w, sprite.h, 1254, 1254);
    }
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        var s = Sprite.PANEL; int border = Math.min(20, Math.min(w, h) / 3), cut = 65;
        int[] dx = {x, x + border, x + w - border, x + w};
        int[] dy = {y, y + border, y + h - border, y + h};
        int[] sx = {s.u, s.u + cut, s.u + s.w - cut, s.u + s.w};
        int[] sy = {s.v, s.v + cut, s.v + s.h - cut, s.v + s.h};
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++)
            g.blit(ATLAS, dx[col], dy[row], dx[col + 1] - dx[col], dy[row + 1] - dy[row],
                sx[col], sy[row], sx[col + 1] - sx[col], sy[row + 1] - sy[row], 1254, 1254);
    }
    public static void anchor(GuiGraphics g, int x, int y, int size) {
        var textures = Minecraft.getInstance().getTextureManager();
        if (!(textures.getTexture(ANCHOR, null) instanceof MarkerTexture)) textures.register(ANCHOR, new MarkerTexture(ANCHOR));
        textures.getTexture(ANCHOR).setFilter(true, true);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        g.blit(ANCHOR, x, y, size, size, 0, 0, 1, 1, 1, 1);
    }
    private static final class MarkerTexture extends SimpleTexture {
        MarkerTexture(ResourceLocation location) { super(location); }
        @Override public void load(ResourceManager resources) throws IOException {
            super.load(resources);
            if (RenderSystem.isOnRenderThreadOrInit()) mipmaps(); else RenderSystem.recordRenderCall(this::mipmaps);
        }
        private void mipmaps() {
            bind();
            int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            int levels = 31 - Integer.numberOfLeadingZeros(Math.max(w, h));
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, levels);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            setFilter(true, true);
        }
    }
    public static final class InkEditBox extends EditBox {
        public InkEditBox(Font font, int x, int y, int width, int height, Component label) {
            super(font, x, y, width, height, label);
            setBordered(false); setTextShadow(false); setTextColor(INK);
        }
        @Override public void renderWidget(GuiGraphics g, int x, int y, float partialTick) {
            // Modern UI's EditBox mixin hard-codes shadows; retain its input handling.
            var ink = new GuiGraphics(Minecraft.getInstance(), g.bufferSource()) {
                @Override public int drawString(Font f, String s, float px, float py, int color, boolean shadow) {
                    return super.drawString(f, s, px, py, color, false);
                }
                @Override public int drawString(Font f, FormattedCharSequence s, float px, float py, int color, boolean shadow) {
                    return super.drawString(f, s, px, py, color, false);
                }
            };
            ink.pose().last().pose().set(g.pose().last().pose());
            setTextColor(getValue().isEmpty() && !isFocused() ? MUTED : INK);
            super.renderWidget(ink, x, y, partialTick);
        }
    }
    public static final class Control extends Button {
        private final Sprite icon;
        private final boolean round;
        public Control(int x, int y, int w, int h, Component label, Sprite icon, boolean round, OnPress action) {
            super(x, y, w, h, label, action, DEFAULT_NARRATION); this.icon = icon; this.round = round;
        }
        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            prepare();
            float tint = isHoveredOrFocused() ? 1.06f : 1; g.setColor(tint, tint, tint, active ? 1 : .55f);
            sprite(g, round ? Sprite.ROUND : Sprite.BAR, getX(), getY(), width, height);
            g.setColor(1, 1, 1, 1);
            if (round) {
                if (icon != null) sprite(g, icon, getX() + width / 3, getY() + height / 3, width / 3, height / 3);
                else g.drawString(Minecraft.getInstance().font, getMessage(), getX() + (width - Minecraft.getInstance().font.width(getMessage())) / 2,
                    getY() + (height - 8) / 2, INK, false);
            } else {
                int left = getX() + 11;
                if (icon != null) { sprite(g, icon, left, getY() + (height - 14) / 2, 14, 14); left += 19; }
                var font = Minecraft.getInstance().font;
                String text = font.plainSubstrByWidth(getMessage().getString(), Math.max(0, getX() + width - 10 - left));
                g.drawString(font, text, icon == null ? getX() + (width - font.width(text)) / 2 : left, getY() + (height - 8) / 2, INK, false);
            }
        }
    }
}
