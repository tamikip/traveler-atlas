package com.tamikip.atlas.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.tamikip.atlas.TravelerAtlas;
import com.tamikip.atlas.data.QuestNotices;
import net.minecraft.client.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = TravelerAtlas.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class QuestClient {
    public static final KeyMapping OPEN = new KeyMapping("key.traveler_atlas.quests", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.traveler_atlas");
    private static QuestScreen.Entry tracked;
    private static final QuestNotices NOTICES = new QuestNotices();
    private static boolean keysChecked;
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
        TravelerAtlas.questReceiver = StoryClient::receive;
        TravelerAtlas.questCatalogReceiver = StoryClient::receive;
        NeoForge.EVENT_BUS.addListener(QuestClient::tick);
        NeoForge.EVENT_BUS.addListener(QuestClient::logout);
        NeoForge.EVENT_BUS.addListener(QuestClient::commands);
        NeoForge.EVENT_BUS.addListener(NavigationClient::project);
    }
    @SubscribeEvent public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(TravelerAtlas.ID, "quest_tracker"),
            (g, time) -> QuestOverlay.render(g, time.getGameTimeDeltaPartialTick(false)));
    }
    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!keysChecked) { migrateCutsceneKey(); keysChecked = true; }
        NavigationClient.tick();
        if (mc.player != null) StoryClient.tick();
        NOTICES.tick(mc.player != null && mc.screen == null && !mc.options.hideGui && !mc.isPaused());
        while (OPEN.consumeClick()) if (mc.player != null && mc.screen == null) mc.setScreen(new QuestScreen());
    }
    private static void migrateCutsceneKey() {
        var mc = Minecraft.getInstance();
        var folder = mc.gameDirectory.toPath().resolve("config/traveler_atlas");
        var done = folder.resolve("quest-key-migration.done");
        if (java.nio.file.Files.exists(done) || !OPEN.matches(GLFW.GLFW_KEY_J, 0)) return;
        try {
            java.nio.file.Files.createDirectories(folder);
            var options = mc.gameDirectory.toPath().resolve("options.txt");
            var backup = folder.resolve("options-before-quest-key-migration.txt");
            if (java.nio.file.Files.isRegularFile(options) && !java.nio.file.Files.exists(backup)) java.nio.file.Files.copy(options, backup);
            for (var key : mc.options.keyMappings)
                if (key.getName().equals("fdlib.key.end_cutscene") && key.same(OPEN)) key.setKey(InputConstants.UNKNOWN);
            KeyMapping.resetMapping(); mc.options.save();
            java.nio.file.Files.writeString(done, "J opens quests; conflicting fdlib cutscene binding cleared. All bindings remain editable in Controls.\n");
        } catch (java.io.IOException e) {
            System.getLogger("TravelerAtlas").log(System.Logger.Level.WARNING, "Could not save quest key migration", e);
        }
    }
    private static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("questpreview")
            .then(net.minecraft.commands.Commands.literal("start").executes(context -> {
                if (!QuestScreen.PREVIEW.isEmpty()) showStarted(QuestScreen.PREVIEW.getFirst()); return 1;
            }))
            .then(net.minecraft.commands.Commands.literal("complete").executes(context -> {
                if (!QuestScreen.PREVIEW.isEmpty()) showCompleted(tracked == null || StoryClient.isStory(tracked) ? QuestScreen.PREVIEW.getFirst() : tracked); return 1;
            })));
    }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { tracked = null; NOTICES.clear(); NavigationClient.reset(); StoryClient.reset(); }
    public static QuestNotices notices() { return NOTICES; }
    public static void showStarted(QuestScreen.Entry entry) {
        tracked = entry; NavigationClient.select(entry); NOTICES.show(new QuestNotices.Notice(entry.id(), false));
    }
    public static void showCompleted(QuestScreen.Entry entry) {
        if (tracked != null && tracked.id().equals(entry.id())) clearTracking();
        NOTICES.show(new QuestNotices.Notice(entry.id(), true));
    }
    public static QuestScreen.Entry tracked() { return tracked; }
    public static void clearTracking() { tracked = null; NavigationClient.stop(); }
    public static void track(QuestScreen.Entry entry) {
        tracked = tracked != null && tracked.id().equals(entry.id()) ? null : entry;
        NavigationClient.select(tracked);
    }
}
