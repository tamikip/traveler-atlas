package com.tamikip.atlasverify;

import com.tamikip.atlas.AtlasConfig;
import com.tamikip.atlas.client.*;
import com.tamikip.atlas.data.*;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

final class CacheVerification {
    private final Minecraft mc = Minecraft.getInstance();
    private final Path output = Path.of("../../output");
    private final ResourceLocation clouds = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "fog/clouds");
    private Map<ResourceLocation, AbstractTexture> saved;
    private AbstractTexture fog;
    private int stage, ticks, closedAt, checks;
    private boolean hidden, capture;
    private CompletableFuture<?> reload;
    CacheVerification() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::render);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }
    private void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
        checks++; System.out.println("ATLAS_CACHE_PASS " + message);
    }
    private static Object field(Object owner, String name) {
        try {
            var field = (owner instanceof Class<?> type ? type : owner.getClass()).getDeclaredField(name);
            field.setAccessible(true); return field.get(owner instanceof Class<?> ? null : owner);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }
    private Map<ResourceLocation, AbstractTexture> snapshot(AtlasScreen screen) {
        var result = new HashMap<ResourceLocation, AbstractTexture>();
        for (var entry : ((Map<?, ?>) field(field(screen, "textures"), "textures")).values()) {
            var id = (ResourceLocation) field(entry, "id");
            if (id != null) result.put(id, mc.getTextureManager().getTexture(id, null));
        }
        return result;
    }
    private boolean retained() {
        return saved.entrySet().stream().allMatch(e -> mc.getTextureManager().getTexture(e.getKey(), null) == e.getValue());
    }
    private void pressure(AtlasScreen screen) {
        var cache = field(screen, "textures");
        @SuppressWarnings("unchecked") var entries = (Map<Object, Object>) field(cache, "textures");
        var injected = new ArrayList<ResourceLocation>();
        try {
            var keyType = Class.forName(cache.getClass().getName() + "$Key");
            var key = keyType.getDeclaredConstructor(int.class, int.class, int.class, int.class); key.setAccessible(true);
            var entryType = Class.forName(cache.getClass().getName() + "$Entry");
            var entryConstructor = entryType.getDeclaredConstructor(); entryConstructor.setAccessible(true);
            var textureId = entryType.getDeclaredField("id"); textureId.setAccessible(true);
            for (int i = 0; i < 20; i++) {
                var id = ResourceLocation.fromNamespaceAndPath("atlas_client_check", "cache_pressure/" + i);
                mc.getTextureManager().register(id, new DynamicTexture(new NativeImage(520, 520, true)));
                var entry = entryConstructor.newInstance(); textureId.set(entry, id); injected.add(id);
                entries.put(key.newInstance(999000 + i * 128, 999000, 128, 4), entry);
            }
            var retain = cache.getClass().getDeclaredMethod("retain", Set.class); retain.setAccessible(true); retain.invoke(cache, Set.of());
            long pixels = 0;
            for (var entryKey : entries.keySet()) {
                long size = (int) field(entryKey, "span") * (int) field(entryKey, "density") + Cartography.GUTTER * 2;
                pixels += size * size;
            }
            check(pixels <= (long) field(cache.getClass(), "CACHE_PIXELS"), "inactive terrain is evicted at pixel capacity");
            check(entries.size() <= (int) field(cache.getClass(), "CACHE_ENTRIES"), "cache entry count stays bounded");
            check(injected.stream().anyMatch(id -> mc.getTextureManager().getTexture(id, null) == null), "eviction releases GPU textures");
            check(mc.getTextureManager().getTexture(injected.getLast(), null) != null, "eviction keeps most recently added textures");
            check(screen.readyDetailDensity() > 0, "capacity pressure never removes currently visible terrain");
            @SuppressWarnings("unchecked") var visible = (Set<Object>) field(cache, "visible");
            var originalVisible = new HashSet<>(visible);
            for (int i = 20; i < 24; i++) {
                var id = ResourceLocation.fromNamespaceAndPath("atlas_client_check", "cache_pressure/" + i);
                mc.getTextureManager().register(id, new DynamicTexture(new NativeImage(520, 520, true)));
                var entry = entryConstructor.newInstance(); textureId.set(entry, id);
                entries.put(key.newInstance(999000 + i * 128, 999000, 128, 4), entry);
            }
            visible.addAll(entries.keySet());
            var remaining = snapshot(screen);
            var suspend = cache.getClass().getDeclaredMethod("suspend"); suspend.setAccessible(true); suspend.invoke(cache);
            check(remaining.entrySet().stream().allMatch(e -> mc.getTextureManager().getTexture(e.getKey(), null) == e.getValue()),
                "closing preserves the complete last viewport under cache pressure");
            entries.entrySet().removeIf(e -> {
                var id = (ResourceLocation) field(e.getValue(), "id");
                if (id == null || !id.getNamespace().equals("atlas_client_check")) return false;
                mc.getTextureManager().release(id); return true;
            });
            visible.retainAll(originalVisible);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }
    private AtlasScreen open() {
        var map = new AtlasScreen(); map.view.x = map.view.z = 32128; map.view.scale = 2;
        mc.setScreen(map); return map;
    }
    private void tick(ClientTickEvent.Post event) {
        if (mc.player == null || mc.level == null) return;
        if (++ticks > 1800) throw new AssertionError("Map cache verification timeout at stage " + stage);
        if (stage == 0 && ticks >= 40) {
            AtlasClient.ensureSession(); var data = AtlasClient.data();
            for (int z = 31744; z < 32512; z += 4) for (int x = 31744; x < 32512; x += 4)
                data.put(x, z, "minecraft:plains", 0x8BA762, 80 + (int) (10 * Math.sin(x * .03) * Math.cos(z * .03)));
            open(); stage = 1;
        } else if (stage == 2) {
            saved = snapshot((AtlasScreen) mc.screen); fog = mc.getTextureManager().getTexture(clouds, null);
            mc.setScreen(null);
            check(retained(), "closing map preserves uploaded terrain textures");
            check(mc.getTextureManager().getTexture(clouds, null) == fog, "closing map preserves generated fog texture");
            closedAt = ticks; stage = 3;
        } else if (stage == 3 && ticks - closedAt >= 20) { open(); stage = 4; }
        else if (stage == 5) { ((AtlasScreen) mc.screen).view.x += 8192; stage = 6; }
        else if (stage == 7) { ((AtlasScreen) mc.screen).view.x -= 8192; stage = 8; }
        else if (stage == 9) {
            saved = snapshot((AtlasScreen) mc.screen);
            AtlasClient.data().put(32128, 32128, "minecraft:plains", 0xCBAC69, 150); stage = 10;
        } else if (stage == 11) {
            saved = snapshot((AtlasScreen) mc.screen); mc.setScreen(null); reload = mc.reloadResourcePacks(); stage = 12;
        } else if (stage == 12 && reload.isDone()) {
            reload.join();
            check(saved.keySet().stream().allMatch(id -> mc.getTextureManager().getTexture(id, null) == null), "resource reload releases old terrain cache");
            check(mc.getTextureManager().getTexture(clouds, null) == null, "resource reload releases old fog cache");
            open(); stage = 13;
        } else if (stage == 14) {
            saved = snapshot((AtlasScreen) mc.screen);
            AtlasConfig.REGION_MODE.set(AtlasConfig.RegionMode.RPG_REALMS);
            @SuppressWarnings("unchecked") var layouts = (Map<String, RegionOverlay>) field(AtlasClient.class, "realmLayouts");
            layouts.put(AtlasClient.dimension(), new RegionOverlay((x, z) -> "rpgworld:cache_test")); stage = 15;
        } else if (stage == 17) {
            saved = snapshot((AtlasScreen) mc.screen); mc.setScreen(null);
            mc.getSingleplayerServer().execute(() -> {
                var player = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                player.teleportTo(mc.getSingleplayerServer().getLevel(Level.NETHER), 0, 80, 0, Set.of(), 0, 0);
            }); stage = 18;
        } else if (stage == 18 && mc.level.dimension() == Level.NETHER) {
            AtlasClient.ensureSession();
            check(saved.keySet().stream().allMatch(id -> mc.getTextureManager().getTexture(id, null) == null), "dimension switch releases previous terrain textures");
            check(mc.getTextureManager().getTexture(clouds, null) == null, "dimension switch releases previous fog texture");
            open(); stage = 19;
        } else if (stage == 20) {
            stage = 21; mc.setScreen(null); mc.level.disconnect(); mc.disconnect();
            check(mc.getTextureManager().getTexture(clouds, null) == null, "logout releases session fog texture");
            try { Files.writeString(output.resolve("cache-validation.json"), "{\"status\":\"passed\",\"scope\":\"map_cache\",\"checks\":" + checks + "}"); }
            catch (Exception e) { throw new RuntimeException(e); }
            mc.stop();
        }
    }
    private void render(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AtlasScreen map)) return;
        switch (stage) {
            case 1 -> {
                if (map.readyDetailDensity() == 0) return;
                check(!snapshot(map).isEmpty(), "initial map uploads real GPU terrain textures"); stage = 2;
            }
            case 4 -> {
                check(map.readyDetailDensity() > 0, "reopening map draws full cached detail on its first frame");
                check(retained(), "reopening reuses existing GPU textures"); capture = true; stage = 5;
            }
            case 6 -> { check(retained(), "panning away preserves recent terrain textures"); stage = 7; }
            case 8 -> {
                check(map.readyDetailDensity() > 0, "panning back draws full cached detail on its first frame"); pressure(map); stage = 9;
            }
            case 10 -> {
                if (retained()) return;
                check(map.readyDetailDensity() > 0, "terrain remains visible during incremental refresh");
                check(true, "changed terrain replaces cached GPU textures"); stage = 11;
            }
            case 13 -> { if (map.readyDetailDensity() > 0) { check(true, "map rebuilds after resource reload"); stage = 14; } }
            case 15 -> { check(map.readyDetailDensity() == 0, "changing biome mode invalidates previous boundary textures"); stage = 16; }
            case 16 -> { if (map.readyDetailDensity() > 0) { check(true, "realm boundaries rebuild with new region layout"); stage = 17; } }
            case 19 -> { check(map.readyDetailDensity() == 0, "new dimension never displays cached overworld terrain"); stage = 20; }
        }
    }
    private void frame(RenderFrameEvent.Post event) {
        if (!hidden) { org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow()); hidden = true; }
        if (!capture) return;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(output.resolve("atlas-cache-first-frame.png")); }
        catch (Exception e) { throw new RuntimeException(e); }
        capture = false;
    }
}
