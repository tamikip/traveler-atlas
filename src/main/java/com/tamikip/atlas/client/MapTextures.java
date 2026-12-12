package com.tamikip.atlas.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.tamikip.atlas.data.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.util.concurrent.*;

final class MapTextures implements AutoCloseable {
    private static final ExecutorService PAINTER = Executors.newSingleThreadExecutor(r -> {
        var thread = new Thread(r, "Atlas Illustrator"); thread.setDaemon(true); return thread;
    });
    private record Key(int x, int z, int span, int density) {}
    private record Scene(long signature, Cartography drawing) {}
    private record Part(Entry entry, int x, int y, int width, int height, int u, int v, int span, int size) {}
    private static final class Entry {
        ResourceLocation id;
        long revision = Long.MIN_VALUE, requested;
        boolean borders, requestedBorders;
        Future<Cartography.Raster> painting;
        Cartography.Raster raster;
        ResourceLocation raised, mask;
        BiomeRegion hoverRegion, requestedHover;
        Future<int[]> hoverPainting;
    }
    private static final long CACHE_PIXELS = 4L * 1024 * 1024;
    private static final int CACHE_ENTRIES = 128;
    private final Map<Key, Entry> textures = new LinkedHashMap<>(16, .75f, true);
    private final LinkedHashMap<Long, Scene> scenes = new LinkedHashMap<>(16, .75f, true);
    private final Set<Key> visible = new HashSet<>();
    private final List<Part> parts = new ArrayList<>();
    private RenderLod lod = RenderLod.forDensity(1);
    private int budget, screenWidth, screenHeight;
    void begin(double density, int width, int height) {
        budget = 2; visible.clear(); parts.clear(); screenWidth = width; screenHeight = height; lod = RenderLod.forDensity(density);
    }
    int readyDensity() {
        boolean found = false;
        for (var key : visible) if (key.density == lod.density()) {
            var entry = textures.get(key);
            if (entry == null || entry.id == null) return 0;
            found = true;
        }
        return found ? lod.density() : 0;
    }
    void draw(GuiGraphics graphics, AtlasData data, AtlasData.Tile tile, int x, int y, int width, int height, boolean borders) {
        long signature = tile.revision;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            var neighbor = data.tile(tile.x + dx, tile.z + dz, false);
            signature = signature * 31 + (neighbor == null ? 0 : neighbor.revision + 1);
            signature = signature * 31 + data.surfaces().revision(tile.x + dx, tile.z + dz);
        }
        int originX = tile.x * AtlasData.SPAN, originZ = tile.z * AtlasData.SPAN;
        var base = drawPart(graphics, data, tile, new Key(originX, originZ, AtlasData.SPAN, 1), signature, x, y, width, height, borders, lod.density() == 1);
        if (lod.density() == 1) return;
        for (int oz = 0; oz < AtlasData.SPAN; oz += lod.span()) for (int ox = 0; ox < AtlasData.SPAN; ox += lod.span()) {
            int sx = x + (int) Math.round(ox * width / (double) AtlasData.SPAN);
            int sy = y + (int) Math.round(oz * height / (double) AtlasData.SPAN);
            int sw = x + (int) Math.round((ox + lod.span()) * width / (double) AtlasData.SPAN) - sx;
            int sh = y + (int) Math.round((oz + lod.span()) * height / (double) AtlasData.SPAN) - sy;
            if (sx >= screenWidth || sx + sw <= 0 || sy >= screenHeight || sy + sh <= 0) continue;
            var detail = drawPart(graphics, data, tile, new Key(originX + ox, originZ + oz, lod.span(), lod.density()), signature, sx, sy, sw, sh, borders, true);
            if (detail == null && base != null) {
                RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
                graphics.blit(base, sx, sy, sw, sh, Cartography.GUTTER + ox, Cartography.GUTTER + oz,
                    lod.span(), lod.span(), Cartography.PIXELS, Cartography.PIXELS);
                parts.add(new Part(textures.get(new Key(originX, originZ, AtlasData.SPAN, 1)), sx, sy, sw, sh,
                    Cartography.GUTTER + ox, Cartography.GUTTER + oz, lod.span(), Cartography.PIXELS));
            }
        }
    }
    private ResourceLocation drawPart(GuiGraphics graphics, AtlasData data, AtlasData.Tile tile, Key key, long signature,
                          int x, int y, int width, int height, boolean borders, boolean paint) {
        visible.add(key);
        var entry = textures.computeIfAbsent(key, ignored -> new Entry());
        int content = key.span * key.density, size = content + Cartography.GUTTER * 2;
        if (entry.painting != null && entry.painting.isDone()) {
            try {
                entry.raster = entry.painting.get();
                clearHover(entry);
                if (entry.id != null) Minecraft.getInstance().getTextureManager().release(entry.id);
                entry.id = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "tile/" + key.x + "_" + key.z + "_" + key.span + "_" + key.density);
                upload(entry.id, entry.raster.colors(), size, false);
                entry.revision = entry.requested; entry.borders = entry.requestedBorders;
            } catch (CancellationException ignored) {
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException e) {
                System.getLogger("TravelerAtlas").log(System.Logger.Level.ERROR, "Map painting failed", e.getCause());
            }
            entry.painting = null;
        }
        if (entry.painting == null && budget > 0 && (entry.revision != signature || entry.borders != borders)
            && jobs() < 4) {
            budget--;
            long parent = AtlasData.key(tile.x, tile.z);
            var scene = scenes.get(parent);
            if (scene == null || scene.signature != signature) {
                scene = new Scene(signature, new Cartography(data, tile)); scenes.put(parent, scene);
                while (scenes.size() > 24) scenes.remove(scenes.keySet().iterator().next());
            }
            var drawing = scene.drawing;
            entry.requested = signature; entry.requestedBorders = borders;
            entry.painting = PAINTER.submit(() -> drawing.rasterPart(key.x - tile.x * AtlasData.SPAN,
                key.z - tile.z * AtlasData.SPAN, key.span, key.density, borders));
        }
        if (entry.id != null && paint) {
            RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
            graphics.blit(entry.id, x, y, width, height, Cartography.GUTTER, Cartography.GUTTER, content, content, size, size);
            parts.add(new Part(entry, x, y, width, height, Cartography.GUTTER, Cartography.GUTTER, content, size));
        }
        return entry.id;
    }
    private long jobs() {
        return textures.values().stream().mapToInt(e -> (e.painting == null || e.painting.isDone() ? 0 : 1)
            + (e.hoverPainting == null || e.hoverPainting.isDone() ? 0 : 1)).sum();
    }
    Cartography.Point pick(int x, int y) {
        for (var part : parts) if (x >= part.x && y >= part.y && x < part.x + part.width && y < part.y + part.height)
            return part.entry.raster.pick(part.u + (int) ((x - part.x) * part.span / (double) part.width),
                part.v + (int) ((y - part.y) * part.span / (double) part.height));
        return null;
    }
    boolean prepareHover(BiomeRegion region) {
        if (region == null) {
            for (var entry : textures.values()) if (entry.hoverPainting != null) {
                entry.hoverPainting.cancel(true); entry.hoverPainting = null;
            }
            return false;
        }
        boolean ready = !parts.isEmpty();
        for (var part : parts) {
            var entry = part.entry;
            if (entry.hoverPainting != null && entry.requestedHover != region) {
                entry.hoverPainting.cancel(true); entry.hoverPainting = null;
            }
            if (entry.hoverPainting != null && entry.hoverPainting.isDone()) {
                try {
                    int[] colors = entry.hoverPainting.get();
                    clearHoverTextures(entry);
                    if (colors.length != 0) {
                        entry.raised = ResourceLocation.fromNamespaceAndPath("traveler_atlas", entry.id.getPath() + "_raised");
                        entry.mask = ResourceLocation.fromNamespaceAndPath("traveler_atlas", entry.id.getPath() + "_mask");
                        upload(entry.raised, colors, entry.raster.size(), false); upload(entry.mask, colors, entry.raster.size(), true);
                    }
                    entry.hoverRegion = entry.requestedHover;
                } catch (CancellationException ignored) {
                } catch (InterruptedException e) { Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    System.getLogger("TravelerAtlas").log(System.Logger.Level.ERROR, "Biome hover painting failed", e.getCause());
                }
                entry.hoverPainting = null;
            }
            if (entry.hoverRegion != region) {
                ready = false;
                if (entry.hoverPainting == null && budget > 0 && jobs() < 4) {
                    budget--; var raster = entry.raster; entry.requestedHover = region;
                    entry.hoverPainting = PAINTER.submit(() -> raster.mask(region));
                }
            }
        }
        return ready;
    }
    void drawHover(GuiGraphics graphics, BiomeRegion region, double amount) {
        if (region == null || amount <= .001) return;
        float alpha = (float) amount, lift = (float) (-4 * amount);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        graphics.setColor(.06f, .13f, .14f, alpha * .22f);
        maskPass(graphics, region, 2, 3); maskPass(graphics, region, -1, 3);
        graphics.setColor(.07f, .17f, .17f, alpha * .48f);
        maskPass(graphics, region, 1, 1);
        graphics.setColor(.22f, .34f, .29f, alpha);
        for (int i = 0; i < 8; i++) maskPass(graphics, region,
            (float) (Math.cos(i * Math.PI / 4) * 2.3), lift + (float) (Math.sin(i * Math.PI / 4) * 2.3));
        graphics.setColor(.91f, .87f, .66f, alpha);
        for (int i = 0; i < 4; i++) maskPass(graphics, region,
            (float) Math.cos(i * Math.PI / 2), lift + (float) Math.sin(i * Math.PI / 2));
        graphics.setColor(1.035f, 1.035f, 1.01f, alpha);
        for (var part : parts) if (part.entry.hoverRegion == region && part.entry.raised != null)
            overlay(graphics, part, part.entry.raised, 0, lift);
        graphics.setColor(1, 1, 1, 1);
    }
    private void maskPass(GuiGraphics graphics, BiomeRegion region, float dx, float dy) {
        for (var part : parts) if (part.entry.hoverRegion == region && part.entry.mask != null)
            overlay(graphics, part, part.entry.mask, dx, dy);
    }
    private static void overlay(GuiGraphics graphics, Part part, ResourceLocation texture, float dx, float dy) {
        graphics.pose().pushPose(); graphics.pose().translate(dx, dy, 0);
        graphics.blit(texture, part.x, part.y, part.width, part.height, part.u, part.v, part.span, part.span, part.size, part.size);
        graphics.pose().popPose();
    }
    private static void upload(ResourceLocation id, int[] colors, int size, boolean mask) {
        var pixels = new NativeImage(size, size, false);
        for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
            int argb = colors[z * size + x];
            pixels.setPixelRGBA(x, z, mask ? argb & 0xFF000000 | 0xFFFFFF
                : argb & 0xFF00FF00 | (argb & 255) << 16 | (argb >>> 16) & 255);
        }
        var texture = new DynamicTexture(pixels); texture.setFilter(true, false);
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }
    private static void clearHoverTextures(Entry entry) {
        if (entry.raised != null) Minecraft.getInstance().getTextureManager().release(entry.raised);
        if (entry.mask != null) Minecraft.getInstance().getTextureManager().release(entry.mask);
        entry.raised = null; entry.mask = null; entry.hoverRegion = null;
    }
    private static void clearHover(Entry entry) {
        if (entry.hoverPainting != null) entry.hoverPainting.cancel(true);
        entry.hoverPainting = null; clearHoverTextures(entry);
    }
    void retain(Set<Long> parents) {
        long pixels = 0;
        for (var entry : textures.entrySet()) {
            pixels += pixels(entry.getKey());
            if (!visible.contains(entry.getKey())) clearHover(entry.getValue());
        }
        var oldest = textures.entrySet().iterator();
        while ((pixels > CACHE_PIXELS || textures.size() > CACHE_ENTRIES) && oldest.hasNext()) {
            var entry = oldest.next();
            if (visible.contains(entry.getKey())) continue;
            pixels -= pixels(entry.getKey()); release(entry.getValue()); oldest.remove();
        }
        scenes.keySet().retainAll(parents);
    }
    private static long pixels(Key key) {
        long size = key.span * key.density + Cartography.GUTTER * 2;
        return size * size;
    }
    void suspend() {
        textures.values().forEach(MapTextures::clearHover); parts.clear();
        retain(Set.of());
    }
    private static void release(Entry entry) {
        if (entry.painting != null) entry.painting.cancel(true);
        clearHover(entry);
        if (entry.id != null) Minecraft.getInstance().getTextureManager().release(entry.id);
    }
    @Override public void close() {
        textures.values().forEach(MapTextures::release); textures.clear(); scenes.clear(); visible.clear(); parts.clear();
    }
}
