package com.tamikip.atlasverify;

import com.tamikip.atlas.*;
import com.tamikip.atlas.client.*;
import com.tamikip.atlas.data.AncientQuest;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

final class StoryVerification {
    private final Minecraft mc = Minecraft.getInstance();
    private int step, ticks, delay, checks;
    private String capture;
    private CompletableFuture<Void> serverTask;
    StoryVerification(int checks) {
        this.checks = checks; NeoForge.EVENT_BUS.addListener(this::tick); NeoForge.EVENT_BUS.addListener(this::frame);
    }
    private void check(boolean value, String message) {
        if (!value) throw new AssertionError(message); checks++; System.out.println("STORY_PASS " + message);
    }
    private Button button(String key) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(b -> b.getMessage().getString().equals(Component.translatable(key).getString())).findFirst().orElseThrow();
    }
    private void teleport(boolean underground) {
        var q = StoryClient.state(); var server = mc.getSingleplayerServer(); var id = mc.player.getUUID();
        serverTask = server.submitAsync(() -> {
            var store = QuestService.data(server.overworld());
            var restored = QuestService.Progress.load(store.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            if (!restored.get(id).equals(q)) throw new AssertionError("Quest save round trip");
            server.overworld().getDataStorage().save();
            var player = server.getPlayerList().getPlayer(id);
            player.teleportTo(server.overworld(), q.x() + .5, underground ? q.y() : 150, q.z() + .5, Set.of(), 0, 45);
        });
    }
    private void tick(ClientTickEvent.Post event) {
        if (step > 10) return;
        if (++ticks > 5000) throw new AssertionError("Ancient city verification timeout");
        if (capture != null || mc.player == null) return;
        if (serverTask != null) { if (!serverTask.isDone()) return; serverTask.join(); serverTask = null; }
        if (delay > 0) { delay--; return; }
        switch (step) {
            case 0 -> {
                mc.setScreen(new QuestScreen()); check(StoryClient.supported(), "Server quest channel available");
                button("quest.ancient.accept").onPress(); check(StoryClient.state().stage() == AncientQuest.SEARCHING, "Accept button requests real structure lookup"); step++;
            }
            case 1 -> {
                if (StoryClient.state().stage() == AncientQuest.SEARCHING) return;
                check(StoryClient.state().stage() == AncientQuest.ACTIVE, "Ancient city found in generated world");
                check(StoryClient.isStory(QuestClient.tracked()), "Accepted quest automatically tracked");
                var target = NavigationClient.active(); check(target != null && target.y() < 0, "Navigation uses underground structure elevation");
                NavigationClient.bind(new NavigationClient.Target("minecraft:overworld", 0, "Override", 0, 0));
                check(NavigationClient.active().equals(target), "Map binding cannot override main quest");
                capture = "quest-ancient-active.png"; step++;
            }
            case 2 -> { mc.setScreen(null); teleport(false); delay = 70; step++; }
            case 3 -> {
                check(StoryClient.state().stage() == AncientQuest.ACTIVE, "Standing above city does not complete quest");
                check(NavigationClient.distance(NavigationClient.active()).getString().matches("[0-9]+ m"), "HUD shows a single total distance including elevation");
                capture = "quest-ancient-navigation.png"; step++;
            }
            case 4 -> { teleport(true); step++; }
            case 5 -> {
                if (StoryClient.state().stage() != AncientQuest.COMPLETE) return;
                check(QuestClient.tracked() == null && NavigationClient.active() == null, "Entering actual city completes quest and clears guidance");
                var server = mc.getSingleplayerServer(); var id = mc.player.getUUID();
                serverTask = server.submitAsync(() -> {
                    var store = QuestService.data(server.overworld());
                    var restored = QuestService.Progress.load(store.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
                    if (restored.get(id).stage() != AncientQuest.COMPLETE) throw new AssertionError("Completion persisted");
                    server.overworld().getDataStorage().save();
                    QuestService.handle(server.getPlayerList().getPlayer(id), new QuestPackets.Request(true));
                });
                delay = 25; step++;
            }
            case 6 -> {
                var notice = QuestClient.notices().current(); if (notice == null || !notice.completed()) return;
                check(StoryClient.state().stage() == AncientQuest.COMPLETE, "Completed quest cannot be accepted twice");
                capture = "quest-ancient-complete.png"; step++;
            }
            case 7 -> {
                mc.setScreen(new QuestScreen()); check(!button("quest.ancient.done").active, "Completed state appears in journal");
                capture = "quest-ancient-journal.png"; step++;
            }
            case 8 -> {
                QuestClient.notices().clear(); StoryClient.reset(); NavigationClient.reset(); StoryClient.request(false); step++;
            }
            case 9 -> {
                if (StoryClient.state().stage() != AncientQuest.COMPLETE) return;
                check(QuestClient.notices().current() == null && NavigationClient.active() == null, "Snapshot restores completion without replaying notice");
                check(Files.isRegularFile(mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/traveler_atlas_quests.dat")), "Progress saved to world data file");
                try { Files.writeString(Path.of("../../output/quest-client-validation.json"), "{\"status\":\"passed\",\"scope\":\"quest_ui_and_ancient_city\",\"checks\":" + checks + "}"); }
                catch (Exception e) { throw new RuntimeException(e); }
                mc.setScreen(null); delay = 20; step++;
            }
            case 10 -> { step++; new DatapackVerification(checks); }
        }
    }
    private void frame(RenderFrameEvent.Post event) {
        if (capture == null) return;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(Path.of("../../output", capture)); }
        catch (Exception e) { throw new RuntimeException(e); }
        capture = null;
    }
}
