package com.tamikip.atlasverify;

import com.tamikip.atlas.*;
import com.tamikip.atlas.client.*;
import com.tamikip.atlas.data.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

final class ArrivalVerification {
    private static final ResourceKey<Level> REALMS = ResourceKey.create(Registries.DIMENSION,
        ResourceLocation.fromNamespaceAndPath("atlas_client_check", "realms"));
    private final Minecraft mc = Minecraft.getInstance();
    private final Path output = Path.of("../../output");
    private int stage, ticks, wait, checks, savedAge;
    private volatile int left, right;
    private volatile String first, second;
    private String capture;
    private boolean hidden;
    private CompletableFuture<?> pending;
    ArrivalVerification() {
        NeoForge.EVENT_BUS.addListener(this::tick); NeoForge.EVENT_BUS.addListener(this::frame);
    }
    private void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message); checks++; System.out.println("ATLAS_ARRIVAL_PASS " + message);
    }
    private void move(int x) {
        pending = CompletableFuture.runAsync(() -> {
            var server = mc.getSingleplayerServer(); var level = server.getLevel(REALMS);
            var player = server.getPlayerList().getPlayers().getFirst();
            int y = (int) com.tamikip.rpgworld.RealmBiomes.terrain(level.getChunkSource().randomState().sampler()).sample(x, 2).height() + 48;
            player.teleportTo(level, x + .5, y, 2.5, Set.of(), 0, 20);
            player.getAbilities().flying = true; player.onUpdateAbilities();
        }, mc.getSingleplayerServer());
    }
    private void next() { stage++; wait = 0; }
    private void tick(ClientTickEvent.Post event) {
        if (mc.player == null || mc.level == null || capture != null) return;
        if (++ticks > 1600) throw new AssertionError("Region arrival timeout at stage " + stage);
        if (pending != null) { if (!pending.isDone()) return; pending.join(); pending = null; wait = 0; }
        wait++; var notice = RegionArrivalClient.notice();
        switch (stage) {
            case 0 -> {
                if (wait < 40) return;
                check(AtlasConfig.REGION_ARRIVAL.get(), "arrival titles are enabled by default");
                AtlasConfig.REGION_MODE.set(AtlasConfig.RegionMode.RPG_REALMS); next();
            }
            case 1 -> {
                if (wait < 25) return;
                check(notice.current() == null, "non-RPG dimensions never emit plate titles");
                mc.options.renderDistance().set(3); mc.options.simulationDistance().set(3);
                pending = CompletableFuture.runAsync(() -> {
                    var server = mc.getSingleplayerServer(); var level = server.getLevel(REALMS);
                    var layout = RealmBridge.describe(level);
                    if (layout == null) throw new AssertionError("Actual RPG generator missing");
                    var overlay = RealmBridge.create(layout); first = overlay.id(0, 0);
                    int border = 128;
                    while (border < 30000 && overlay.id(border, 0).equals(first)) border += 128;
                    while (!overlay.id(border - 4, 0).equals(first)) border -= 4;
                    left = border - 64; right = border + 64;
                    first = overlay.id(left, 2); second = overlay.id(right, 2);
                    if (first.equals(second)) throw new AssertionError("RPG boundary fixture is not distinct");
                    level.setDayTime(6000);
                    var player = server.getPlayerList().getPlayers().getFirst();
                    int y = (int) com.tamikip.rpgworld.RealmBiomes.terrain(level.getChunkSource().randomState().sampler()).sample(left, 2).height() + 48;
                    player.teleportTo(level, left + .5, y, 2.5, Set.of(), 0, 20);
                    player.getAbilities().flying = true; player.onUpdateAbilities();
                }, mc.getSingleplayerServer()); next();
            }
            case 2 -> {
                if (mc.level.dimension() != REALMS || !Objects.equals(first, notice.current()) || notice.age() < 15) return;
                check(AtlasClient.data().regions() != null, "real server generator layout reaches the client");
                check(first.equals(AtlasClient.data().regions().id(mc.player.getBlockX(), mc.player.getBlockZ())), "entry title identifies actual current plate");
                check(!Names.region(first).getString().contains("rpgworld:"), "entry title uses the mod's localized region name");
                capture = "region-arrival.png"; next();
            }
            case 3 -> { savedAge = notice.age(); mc.setScreen(new AtlasScreen()); next(); }
            case 4 -> {
                if (wait < 20) return;
                check(notice.age() == savedAge, "open map pauses region title presentation"); mc.setScreen(null);
                mc.options.hideGui = true; next();
            }
            case 5 -> {
                if (wait < 20) return;
                check(notice.age() == savedAge, "F1 hides title and pauses its lifetime");
                mc.options.hideGui = false; mc.options.guiScale().set(4); mc.resizeDisplay(); next();
            }
            case 6 -> {
                check(first.equals(notice.current()) && notice.age() > savedAge, "entry resumes after restoring HUD");
                capture = "region-arrival-compact.png"; next();
            }
            case 7 -> {
                mc.options.guiScale().set(2); mc.resizeDisplay();
                savedAge = notice.age(); QuestClient.notices().show(new QuestNotices.Notice("traveler_atlas:ancient_city", false)); next();
            }
            case 8 -> {
                if (wait < 20) return;
                check(notice.age() == savedAge, "quest presentation takes priority over region title");
                QuestClient.notices().clear(); move(right); next();
            }
            case 9 -> {
                if (!Objects.equals(second, notice.current()) || notice.age() < 15) return;
                check(second.equals(AtlasClient.data().regions().id(mc.player.getBlockX(), mc.player.getBlockZ())), "crossing a real plate boundary triggers the next title");
                capture = "region-arrival-next.png"; next();
            }
            case 10 -> { AtlasConfig.REGION_ARRIVAL.set(false); next(); }
            case 11 -> {
                check(notice.current() == null, "configuration disables and clears region titles");
                AtlasConfig.REGION_ARRIVAL.set(true); next();
            }
            case 12 -> {
                if (!Objects.equals(second, notice.current()) || notice.age() < 15) return;
                check(true, "configuration can reenable arrival titles");
                AtlasConfig.REGION_MODE.set(AtlasConfig.RegionMode.DEFAULT); next();
            }
            case 13 -> {
                check(notice.current() == null && AtlasClient.data().regions() == null, "biome mode clears the plate presentation");
                AtlasConfig.REGION_MODE.set(AtlasConfig.RegionMode.RPG_REALMS); next();
            }
            case 14 -> {
                if (!Objects.equals(second, notice.current())) return;
                pending = CompletableFuture.runAsync(() -> {
                    var server = mc.getSingleplayerServer(); var player = server.getPlayerList().getPlayers().getFirst();
                    player.teleportTo(server.overworld(), .5, 120, .5, Set.of(), 0, 0);
                }, mc.getSingleplayerServer()); next();
            }
            case 15 -> {
                if (mc.level.dimension() != Level.OVERWORLD || wait < 3) return;
                check(notice.current() == null, "dimension changes cannot retain old plate titles"); next();
            }
            case 16 -> {
                next(); mc.level.disconnect(); mc.disconnect();
                check(notice.current() == null && notice.age() == 0, "logout clears arrival and cooldown state");
                try { Files.writeString(output.resolve("arrival-client-validation.json"), "{\"status\":\"passed\",\"scope\":\"region_arrival\",\"checks\":" + checks + "}"); }
                catch (Exception e) { throw new RuntimeException(e); }
                mc.stop();
            }
        }
    }
    private void frame(RenderFrameEvent.Post event) {
        if (!hidden) { org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow()); hidden = true; }
        if (capture == null) return;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(output.resolve(capture)); }
        catch (Exception e) { throw new RuntimeException(e); }
        capture = null;
    }
}
