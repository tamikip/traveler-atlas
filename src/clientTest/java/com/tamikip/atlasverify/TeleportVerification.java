package com.tamikip.atlasverify;

import com.tamikip.atlas.*;
import com.tamikip.atlas.client.*;
import net.blay09.mods.balm.api.Balm;
import net.blay09.mods.waystones.api.*;
import net.blay09.mods.waystones.api.event.WaystoneTeleportEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;

final class TeleportVerification {
    private final BiConsumer<Boolean, String> check;
    private final Consumer<String> capture;
    private final Runnable finish;
    private final Minecraft mc = Minecraft.getInstance();
    private CompletableFuture<?> pending;
    private int stage, ticks, wait, cursorX, cursorY;
    private boolean trackPointer, removeDuringPrepare;
    private Waystone first, second, secret, distant;
    private ItemStack stone;
    private double xpBefore;
    TeleportVerification(BiConsumer<Boolean, String> check, Consumer<String> capture, Runnable finish) {
        this.check = check; this.capture = capture; this.finish = finish;
        NeoForge.EVENT_BUS.addListener(this::render);
        Balm.getEvents().onEvent(WaystoneTeleportEvent.Prepare.class, event -> {
            if (removeDuringPrepare) { player().getInventory().setItem(12, ItemStack.EMPTY); removeDuringPrepare = false; }
        });
    }
    private void render(ScreenEvent.Render.Pre event) {
        if (trackPointer && event.getScreen() instanceof AtlasScreen map) {
            event.setCanceled(true); map.render(event.getGuiGraphics(), cursorX, cursorY, event.getPartialTick());
        }
    }
    private ServerPlayer player() { return mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst(); }
    private void server(Runnable action) { pending = CompletableFuture.runAsync(action, mc.getSingleplayerServer()); }
    private void attempt(Waystone target, Consumer<AnchorPackets.Result> assertion) {
        pending = CompletableFuture.supplyAsync(() -> WaystonesCompat.teleport(player(), target.getWaystoneUid()), mc.getSingleplayerServer())
            .thenCompose(Function.identity()).thenAccept(assertion);
    }
    private Waystone place(ServerLevel level, BlockPos pos, String name, boolean activate) {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 4; y++)
            level.setBlock(pos.offset(x, y, z), (y < 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 3);
        var waystone = WaystonesAPI.placeWaystone(level, pos, WaystoneStyles.DEFAULT).orElseThrow();
        ((MutableWaystone) waystone).setName(Component.literal(name));
        ((MutableWaystone) waystone).setVisibility(WaystoneVisibility.ACTIVATION);
        if (activate) WaystonesAPI.activateWaystone(player(), waystone);
        return waystone;
    }
    private void choose(String name) {
        var map = (AtlasScreen) mc.screen;
        map.mouseClicked(70, 80, 0);
        map.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow().setValue(name);
        map.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
    }
    private AbstractWidget teleportButton() {
        return mc.screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(w -> w.getMessage().getString().equals(Component.translatable("atlas.anchor.teleport").getString())).findFirst().orElseThrow();
    }
    void tick() {
        if (++ticks > 1400) throw new AssertionError("Teleport tests timed out at stage " + stage);
        if (pending != null) { if (!pending.isDone()) return; pending.join(); pending = null; wait = 0; }
        if (++wait < 15) return; wait = 0;
        System.out.println("ATLAS_TELEPORT_STAGE " + stage);
        switch (stage++) {
            case 0 -> server(() -> {
                var p = player(); p.setGameMode(GameType.SURVIVAL); p.getInventory().clearContent();
                p.getAbilities().mayfly = p.getAbilities().flying = p.getAbilities().invulnerable = true; p.onUpdateAbilities();
                p.giveExperienceLevels(60);
                var pos = new BlockPos(p.getBlockX() + 48, 250, p.getBlockZ()); var level = p.serverLevel();
                first = place(level, pos, "测试锚点 · 星湾", true);
                second = place(level, pos.offset(96, 0, 0), "测试锚点 · 林间", true);
                secret = place(level, pos.offset(128, 0, 32), "未解锁锚点", false);
                distant = place(p.server.overworld(), new BlockPos(500, 250, 500), "跨维度锚点", true);
                check.accept(!AtlasConfig.QUICK_TELEPORT.get(), "quick teleport defaults off in server config");
                var snapshot = WaystonesCompat.snapshot(p);
                check.accept(snapshot.supported() && !snapshot.quick() && !snapshot.stone(), "server snapshot reports locked policy without stone");
                check.accept(snapshot.anchors().stream().anyMatch(a -> a.id().equals(distant.getWaystoneUid())), "activated cross-dimension anchor is listed");
                check.accept(snapshot.anchors().stream().noneMatch(a -> a.id().equals(secret.getWaystoneUid())), "unactivated private anchor is not exposed");
            });
            case 1 -> attempt(first, r -> check.accept(!r.success(), "default policy denies teleport without stone"));
            case 2 -> server(() -> AtlasConfig.QUICK_TELEPORT.set(true));
            case 3 -> attempt(secret, r -> check.accept(!r.success(), "forged unactivated target rejected even with quick teleport enabled"));
            case 4 -> attempt(first, r -> check.accept(r.success() && player().blockPosition().distSqr(first.getPos()) < 25, "enabled quick teleport uses native safe destination without item"));
            case 5 -> attempt(second, r -> check.accept(!r.success(), "native inventory-button cooldown blocks repeated quick teleport"));
            case 6 -> server(() -> {
                AtlasConfig.QUICK_TELEPORT.set(false);
                stone = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("waystones:warp_stone")));
                player().getInventory().setItem(12, stone);
                check.accept(WaystonesCompat.snapshot(player()).stone(), "warp stone detected in ordinary inventory slot");
                player().getCooldowns().addCooldown(stone.getItem(), 200);
            });
            case 7 -> attempt(second, r -> check.accept(!r.success() && stone.getDamageValue() == 0, "item cooldown blocks teleport without consuming durability"));
            case 8 -> server(() -> player().getCooldowns().removeCooldown(stone.getItem()));
            case 9 -> attempt(second, r -> check.accept(r.success() && stone.getDamageValue() == 1, "carried stone permits teleport while disabled and consumes one durability"));
            case 10 -> server(() -> { xpBefore = player().experienceLevel + (double) player().experienceProgress; });
            case 11 -> attempt(distant, r -> {
                check.accept(r.success() && player().serverLevel() == player().server.overworld(), "native cross-dimension teleport succeeds");
                check.accept(player().experienceLevel + (double) player().experienceProgress < xpBefore, "native XP points are charged on success");
                check.accept(stone.getDamageValue() == 2, "cross-dimension teleport charges one durability");
            });
            case 12 -> server(() -> removeDuringPrepare = true);
            case 13 -> attempt(first, r -> check.accept(!r.success() && stone.getDamageValue() == 2, "removing inventory stone during async preparation cancels teleport without charge"));
            case 14 -> server(() -> {
                player().getInventory().setItem(40, stone);
                check.accept(WaystonesCompat.snapshot(player()).stone(), "offhand warp stone is supported");
                ((MutableWaystone) first).setName(Component.literal("测试锚点 · 已更名"));
                check.accept(WaystonesCompat.snapshot(player()).anchors().stream().anyMatch(a -> a.name().contains("已更名")), "renamed anchors refresh from Waystones data");
                WaystonesAPI.removeWaystoneFromDatabase(player().server, second);
                check.accept(WaystonesCompat.snapshot(player()).anchors().stream().noneMatch(a -> a.id().equals(second.getWaystoneUid())), "deleted anchor removed from snapshot");
            });
            case 15 -> attempt(second, r -> check.accept(!r.success(), "stale deleted target request rejected"));
            case 16 -> { mc.setScreen(new AtlasScreen()); AnchorClient.refresh(); }
            case 17 -> {
                check.accept(AnchorClient.state().supported() && AnchorClient.state().stone(), "live server payload reaches atlas client");
                choose("跨维度锚点"); cursorX = mc.screen.width / 2; cursorY = mc.screen.height / 2; trackPointer = true;
            }
            case 18 -> {
                check.accept(teleportButton().visible && teleportButton().active, "selected anchor exposes enabled teleport button");
                ((AtlasScreen) mc.screen).keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_M, 0, 0);
                check.accept(mc.screen == null && !AnchorClient.pending(), "M closes selected anchor without teleporting");
                mc.setScreen(new AtlasScreen());
            }
            case 19 -> { choose("测试锚点 · 已更名"); }
            case 20 -> {
                var button = teleportButton(); check.accept(button.visible && button.active, "cross-dimension anchor selectable through search");
                mc.screen.mouseClicked(button.getX() + button.getWidth() / 2, button.getY() + 12, 0);
                check.accept(AnchorClient.pending(), "teleport button submits server request");
            }
            case 21 -> {
                if (AnchorClient.pending() || !mc.level.dimension().equals(first.getDimension())) { stage--; break; }
                check.accept(mc.screen == null, "successful teleport closes atlas");
                server(() -> check.accept(stone.getDamageValue() == 3 && player().blockPosition().distSqr(first.getPos()) < 25, "network teleport reaches target and charges exactly once"));
            }
            case 22 -> { mc.setScreen(new AtlasScreen()); }
            case 23 -> { choose("测试锚点 · 已更名"); }
            case 24 -> {
                check.accept(teleportButton().visible, "anchor remains selectable after teleport and reopening map");
                capture.accept("atlas-ui-anchor.png");
            }
            case 25 -> { mc.options.guiScale().set(4); mc.resizeDisplay(); }
            case 26 -> {
                var button = teleportButton();
                check.accept(button.visible && button.getBottom() < mc.screen.height - 48, "anchor teleport button fits above compact bottom toolbar");
                capture.accept("atlas-ui-anchor-compact.png");
            }
            case 27 -> {
                mc.options.guiScale().set(2); mc.resizeDisplay();
                var map = (AtlasScreen) mc.screen; map.view.x = -.25; map.view.z = -90000.25; map.view.scale = 1.7;
                cursorX = map.width / 2; cursorY = map.height / 2;
            }
            case 28 -> {
                var map = (AtlasScreen) mc.screen;
                check.accept(map.pointerX() == -1 && map.pointerZ() == -90001, "mouse coordinate HUD floors negative world coordinates");
                map.mouseClicked(cursorX, cursorY, 0); map.mouseDragged(cursorX + 28, cursorY + 17, 0, 28, 17); map.mouseReleased(cursorX + 28, cursorY + 17, 0);
                map.mouseScrolled(cursorX + 40, cursorY - 20, 0, 2); cursorX += 35; cursorY += 21;
            }
            case 29 -> {
                var map = (AtlasScreen) mc.screen;
                check.accept(map.pointerX() == (int) Math.floor(map.view.worldX(cursorX, map.width))
                    && map.pointerZ() == (int) Math.floor(map.view.worldZ(cursorY, map.height)), "mouse coordinate HUD tracks pan and zoom");
                server(() -> { player().getInventory().clearContent(); AtlasConfig.QUICK_TELEPORT.set(false); });
            }
            case 30 -> { choose("测试锚点 · 已更名"); AnchorClient.refresh(); }
            case 31 -> {
                check.accept(!teleportButton().active && !AnchorClient.state().stone(), "button locks after last warp stone removed");
                capture.accept("atlas-ui-anchor-locked.png");
            }
            case 32 -> { trackPointer = false; mc.setScreen(null); finish.run(); }
            default -> throw new AssertionError("Unknown teleport test stage");
        }
    }
}
