package com.tamikip.atlasverify;

import com.tamikip.atlas.client.*;
import net.blay09.mods.waystones.api.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

final class IconVerification {
    private static final ResourceLocation OLD = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "textures/gui/teleport_anchor.png");
    private static final ResourceLocation NEW = ResourceLocation.fromNamespaceAndPath("traveler_atlas", "textures/gui/teleport_anchor_map.png");
    private final Minecraft mc = Minecraft.getInstance();
    private final Path output = Path.of("../../output");
    private int wait, stage, checks, ticks;
    private boolean compare, hidden;
    private String capture;
    private CompletableFuture<?> pending;
    private volatile UUID anchor;
    IconVerification() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::render);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }
    private void check(boolean pass, String label) {
        if (!pass) throw new AssertionError(label);
        checks++; System.out.println("ATLAS_ICON_PASS " + label);
    }
    private void sampling() {
        var texture = mc.getTextureManager().getTexture(NEW, null);
        check(texture != null, "map icon texture registered"); texture.bind();
        check(GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER) == GL11.GL_LINEAR_MIPMAP_LINEAR, "icon uses trilinear minification");
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int levels = 31 - Integer.numberOfLeadingZeros(width);
        check(GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL) == levels, "full mip chain is available");
        check(GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 5, GL11.GL_TEXTURE_WIDTH) == width >> 5, "small marker samples prefiltered texture level");
    }
    private void tick(ClientTickEvent.Post event) {
        if (mc.player == null || mc.level == null || capture != null) return;
        if (++ticks > 1200) throw new AssertionError("Icon verification timeout");
        if (pending != null) { if (!pending.isDone()) return; pending.join(); pending = null; wait = 0; }
        if (++wait < 30) return; wait = 0;
        switch (stage++) {
            case 0 -> pending = CompletableFuture.runAsync(() -> {
                var server = mc.getSingleplayerServer(); var level = server.overworld();
                var player = server.getPlayerList().getPlayers().getFirst();
                for (int x = -24; x <= 24; x++) for (int z = -12; z <= 12; z++) for (int y = 108; y <= 113; y++)
                    level.setBlock(new BlockPos(x, y, z), (y == 108 ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
                var stone = WaystonesAPI.placeWaystone(level, new BlockPos(14, 109, 0), WaystoneStyles.DEFAULT).orElseThrow();
                ((MutableWaystone) stone).setName(Component.literal("传送锚点")); WaystonesAPI.activateWaystone(player, stone);
                anchor = stone.getWaystoneUid();
                player.teleportTo(level, .5, 111, .5, Set.of(), 0, 0);
                player.getAbilities().flying = true; player.onUpdateAbilities();
            }, mc.getSingleplayerServer());
            case 1 -> { mc.setScreen(new AtlasScreen()); ((AtlasScreen) mc.screen).view.scale = 2; compare = true; }
            case 2 -> {
                check(AnchorClient.state().anchors().stream().anyMatch(a -> a.id().equals(anchor)), "real activated Waystone appears on map");
                sampling(); capture = "atlas-anchor-comparison.png";
            }
            case 3 -> {
                compare = false; var map = (AtlasScreen) mc.screen;
                map.mouseClicked(map.view.screenX(14, map.width), map.view.screenZ(0, map.height), 0);
            }
            case 4 -> {
                check(mc.screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                    .anyMatch(w -> w.visible && w.getMessage().getString().equals("传送")), "updated map marker retains anchor selection");
                capture = "atlas-anchor-map.png";
            }
            case 5 -> {
                mc.options.guiScale().set(4); mc.resizeDisplay(); var map = (AtlasScreen) mc.screen;
                map.mouseClicked(100, 125, 0); compare = true;
            }
            case 6 -> { sampling(); capture = "atlas-anchor-comparison-compact.png"; }
            case 7 -> { mc.options.guiScale().set(2); mc.resizeDisplay(); pending = mc.reloadResourcePacks(); }
            case 8 -> { sampling(); capture = "atlas-anchor-after-reload.png"; }
            case 9 -> {
                try { Files.writeString(output.resolve("client-validation.json"), "{\"status\":\"passed\",\"scope\":\"anchor_icons\",\"checks\":" + checks + "}"); }
                catch (Exception e) { throw new RuntimeException(e); }
                mc.setScreen(null); mc.stop();
            }
        }
    }
    private void render(ScreenEvent.Render.Post event) {
        if (!compare || !(event.getScreen() instanceof AtlasScreen)) return;
        var g = event.getGuiGraphics(); int x = 64, y = 108;
        g.pose().pushPose(); g.pose().translate(0, 0, 800);
        AtlasUi.panel(g, x, y, 180, 128);
        g.drawString(mc.font, "旧版", x + 51, y + 10, AtlasUi.INK, false);
        g.drawString(mc.font, "新版", x + 119, y + 10, AtlasUi.INK, false);
        int row = y + 32;
        for (int size : new int[]{16, 24, 32}) {
            g.drawString(mc.font, size + "px", x + 14, row + (size - 8) / 2, AtlasUi.MUTED, false);
            mc.getTextureManager().getTexture(OLD).setFilter(true, false);
            g.blit(OLD, x + 61 - size / 2, row, size, size, 0, 0, 1, 1, 1, 1);
            AtlasUi.anchor(g, x + 132 - size / 2, row, size); row += size + 7;
        }
        g.pose().popPose();
    }
    private void frame(RenderFrameEvent.Post event) {
        if (!hidden) { org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow()); hidden = true; }
        if (capture == null) return;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(output.resolve(capture)); }
        catch (Exception e) { throw new RuntimeException(e); }
        capture = null;
    }
}
