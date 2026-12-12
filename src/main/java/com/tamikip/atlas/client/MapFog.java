package com.tamikip.atlas.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.tamikip.atlas.data.FogPaint;
import com.tamikip.atlas.data.MapView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

final class MapFog implements AutoCloseable {
    private static final int SIZE = 512, PADDED = SIZE + 2;
    private ResourceLocation texture;
    void draw(GuiGraphics g, MapView view, int width, int height) {
        if (texture == null) {
            var pixels = new NativeImage(PADDED, PADDED, false);
            for (int z = 0; z < PADDED; z++) for (int x = 0; x < PADDED; x++) {
                int color = FogPaint.color((x - .5) * FogPaint.PERIOD / SIZE, (z - .5) * FogPaint.PERIOD / SIZE);
                pixels.setPixelRGBA(x, z, color & 0xFF00FF00 | (color & 255) << 16 | (color >>> 16) & 255);
            }
            texture = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "fog/clouds");
            var dynamic = new DynamicTexture(pixels); dynamic.setFilter(true, false);
            Minecraft.getInstance().getTextureManager().register(texture, dynamic);
        }
        int minX = (int) Math.floor(view.worldX(0, width) / FogPaint.PERIOD);
        int maxX = (int) Math.floor(view.worldX(width, width) / FogPaint.PERIOD);
        int minZ = (int) Math.floor(view.worldZ(0, height) / FogPaint.PERIOD);
        int maxZ = (int) Math.floor(view.worldZ(height, height) / FogPaint.PERIOD);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        for (int z = minZ; z <= maxZ; z++) for (int x = minX; x <= maxX; x++) {
            int left = view.screenX(x * FogPaint.PERIOD, width), top = view.screenZ(z * FogPaint.PERIOD, height);
            int right = view.screenX((x + 1) * FogPaint.PERIOD, width), bottom = view.screenZ((z + 1) * FogPaint.PERIOD, height);
            g.blit(texture, left, top, right - left, bottom - top, 1, 1, SIZE, SIZE, PADDED, PADDED);
        }
    }
    @Override public void close() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(texture);
        texture = null;
    }
}
