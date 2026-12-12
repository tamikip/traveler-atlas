package com.tamikip.atlasverify;

import com.tamikip.atlas.QuestDefinitions;
import com.tamikip.atlas.data.QuestDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

@Mod(value = "atlas_new_world_check", dist = Dist.CLIENT)
public final class NewWorldVerification {
    private int ticks, phase;
    private String capture;
    private CompletableFuture<Void> reload;
    public NewWorldVerification() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }
    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (++ticks > 3600) throw new AssertionError("New world verification timed out");
        if (ticks % 20 != 0 || capture != null) return;
        if (phase == 0 && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            CreateWorldScreen.openFresh(mc, mc.screen);
            if (!(mc.screen instanceof CreateWorldScreen)) throw new AssertionError("Creation screen did not open");
            capture = "new-world-settings.png";
            phase = 1;
        } else if (phase == 1) {
            var screen = (CreateWorldScreen) mc.screen;
            screen.getUiState().setName("AtlasNewWorldRegression");
            screen.getUiState().setWorldType(screen.getUiState().getNormalPresetList().stream()
                .filter(e -> e.preset() != null && e.preset().is(WorldPresets.FLAT)).findFirst().orElseThrow());
            screen.keyPressed(257, 0, 0);
            phase = 2;
        } else if (phase == 2 && mc.screen instanceof ConfirmScreen) {
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(net.minecraft.network.chat.CommonComponents.GUI_YES.getString()))
                .findFirst().orElseThrow().onPress();
        } else if (phase == 2 && mc.player != null && mc.level != null) {
            if (!QuestDefinitions.all.containsKey(QuestDefinition.ANCIENT)) throw new AssertionError("Quest catalog missing after creation");
            var server = mc.getSingleplayerServer();
            reload = server.submit(() -> server.reloadResources(server.getPackRepository().getSelectedIds())).thenCompose(f -> f);
            phase = 3;
        } else if (phase == 3 && reload.isDone()) {
            reload.join();
            if (!QuestDefinitions.all.containsKey(QuestDefinition.ANCIENT)) throw new AssertionError("Quest catalog missing after reload");
            capture = "new-world-entered.png";
            phase = 4;
        } else if (phase == 4) {
            try {
                Files.writeString(Path.of("../../output/new-world-validation.json"),
                    "{\"status\":\"passed\",\"creation_screen\":true,\"fresh_world_entered\":true,\"quest_reload\":true}");
            } catch (Exception e) { throw new RuntimeException(e); }
            System.out.println("NEW_WORLD_CLIENT_PASS");
            mc.stop();
            phase = 5;
        }
    }
    private void frame(RenderFrameEvent.Post event) {
        if (capture == null) return;
        try (var image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            image.writeToFile(Path.of("../../output", capture));
        } catch (Exception e) { throw new RuntimeException(e); }
        capture = null;
    }
}
