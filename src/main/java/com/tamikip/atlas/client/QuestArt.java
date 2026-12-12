package com.tamikip.atlas.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

final class QuestArt {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "textures/gui/quest_artwork.png");
    static void icon(GuiGraphics g, int id, int x, int y, int size, int color) {
        blit(g, x, y, size, size, id % 4 * 256, id / 4 * 256, 256, 256, color);
    }
    static void pill(GuiGraphics g, int x, int y, int w, int h, int color) {
        int cap = Math.min(h / 2, w / 2);
        blit(g, x, y, cap, h, 517, 855, 41, 82, color);
        blit(g, x + cap, y, w - cap * 2, h, 558, 855, 164, 82, color);
        blit(g, x + w - cap, y, cap, h, 722, 855, 41, 82, color);
    }
    private static void blit(GuiGraphics g, int x, int y, int w, int h, int u, int v, int sw, int sh, int color) {
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        Minecraft.getInstance().getTextureManager().getTexture(TEXTURE).setFilter(true, false);
        RenderSystem.setShaderColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
        g.blit(TEXTURE, x, y, w, h, u, v, sw, sh, 1024, 1024);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }
}
