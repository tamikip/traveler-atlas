package com.tamikip.atlasverify;

import com.tamikip.atlas.client.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import java.nio.file.*;

final class QuestVerification {
    private final Minecraft mc = Minecraft.getInstance();
    private int ticks, stage, checks, referenceWidth, captureRetries;
    private boolean hidden, finished;
    private String capture;
    private long waypoint;
    QuestVerification() {
        NeoForge.EVENT_BUS.addListener(this::tick); NeoForge.EVENT_BUS.addListener(this::frame);
    }
    private void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++; System.out.println("QUEST_PASS " + message);
    }
    private Button button(String key) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(b -> b.getMessage().getString().equals(Component.translatable(key).getString())).findFirst().orElseThrow();
    }
    private boolean hasButton(String key) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .anyMatch(b -> b.getMessage().getString().equals(Component.translatable(key).getString()));
    }
    private void tick(ClientTickEvent.Post event) {
        if (finished || mc.player == null || mc.level == null || capture != null) return;
        if (++ticks > 960) throw new AssertionError("Quest verification timeout");
        if (ticks % 30 != 0) return;
        switch (stage++) {
            case 0 -> KeyMapping.click(QuestClient.OPEN.getKey());
            case 1 -> {
                check(mc.screen instanceof QuestScreen, "J opens quest journal");
                referenceWidth = mc.screen.width;
                check(((QuestScreen) mc.screen).selected().id().equals("traveler_atlas:ancient_city"), "Playable main quest selected");
                button("quest.group.0").onPress();
                check(!hasButton("quest.sample.departure"), "Collapsed group hides quest rows");
                button("quest.group.0").onPress();
                check(hasButton("quest.sample.departure"), "Expanded group restores quest rows");
                capture = "quest-main.png";
            }
            case 2 -> {
                button("quest.sample.echo").onPress();
                check(((QuestScreen) mc.screen).selected().id().equals("traveler_atlas:echo"), "Select another main quest");
                button("quest.track").onPress();
                check(QuestClient.tracked().id().equals("traveler_atlas:echo"), "Track chosen preview");
                ((QuestScreen) mc.screen).keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_J, 0, 0);
                check(mc.screen == null, "J closes journal");
                capture = "quest-tracker.png";
            }
            case 3 -> {
                KeyMapping.click(QuestClient.OPEN.getKey());
            }
            case 4 -> {
                for (int i = 1; i < 4; i++) {
                    button("quest.category." + i).onPress();
                    check(((QuestScreen) mc.screen).selected().category() == i, "Category " + i + " selects own quest");
                }
                button("quest.category.0").onPress();
                button("quest.sample.echo").onPress();
                button("quest.untrack").onPress();
                check(QuestClient.tracked() == null, "Untracking clears HUD");
                mc.options.guiScale().set(4); mc.resizeDisplay();
            }
            case 5 -> {
                check(mc.screen instanceof QuestScreen, "Journal survives GUI scaling");
                check(mc.screen.width == referenceWidth, "Reference proportions independent of Minecraft GUI scale");
                var first = button("quest.sample.departure");
                double scale = (double) mc.getWindow().getGuiScaledWidth() / mc.screen.width;
                double x = (first.getX() + first.getWidth() / 2.0) * scale;
                double y = (first.getY() + first.getHeight() / 2.0) * scale;
                mc.screen.mouseClicked(x, y, 0); mc.screen.mouseReleased(x, y, 0);
                check(((QuestScreen) mc.screen).selected().id().equals("traveler_atlas:departure"), "Scaled mouse input hits rendered quest row");
                ((QuestScreen) mc.screen).mouseScrolled(mc.getWindow().getGuiScaledWidth() - 30, 105, 0, -12);
                check(mc.screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                    .allMatch(w -> w.getX() >= 0 && w.getY() >= 0 && w.getX() + w.getWidth() <= mc.screen.width && w.getY() + w.getHeight() <= mc.screen.height), "Compact controls inside viewport");
                capture = "quest-compact.png";
            }
            case 6 -> {
                button("quest.category.all").onPress();
                ((QuestScreen) mc.screen).mouseScrolled(110, 110, 0, -100);
                check(hasButton("quest.sample.ruins"), "Scroll reaches final quest group");
                button("quest.sample.ruins").onPress();
                check(((QuestScreen) mc.screen).selected().category() == 2, "Scrolled quest remains selectable");
                mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check(mc.screen == null, "Escape closes journal");
                mc.options.guiScale().set(2); mc.resizeDisplay();
                KeyMapping.click(AtlasClient.OPEN.getKey());
            }
            case 7 -> {
                check(mc.screen instanceof AtlasScreen, "M still opens exploration map");
                mc.setScreen(null);
                QuestClient.showStarted(QuestScreen.PREVIEW.getFirst());
            }
            case 8 -> {
                check(QuestClient.notices().current() != null && !QuestClient.notices().current().completed(), "Started presentation active");
                check(QuestClient.tracked() != null, "Started quest appears in tracker");
                capture = "quest-started.png";
            }
            case 9 -> {
                QuestClient.showCompleted(QuestScreen.PREVIEW.getFirst());
                check(QuestClient.tracked() == null, "Completed quest clears its tracker");
                check(QuestClient.notices().pending() == 1, "Completion queued behind start");
            }
            case 12 -> {
                check(QuestClient.notices().current() != null && QuestClient.notices().current().completed(), "Completion presentation active");
                capture = "quest-completed.png";
            }
            case 16 -> {
                check(QuestClient.notices().current() == null, "Presentation fades away");
                var point = AtlasClient.waypoints().put(0, "林间营地", 0, 96); waypoint = point.id();
                QuestClient.track(QuestScreen.PREVIEW.getFirst());
                mc.setScreen(new AtlasScreen());
            }
            case 17 -> {
                var map = (AtlasScreen) mc.screen;
                int x = map.view.screenX(0, map.width), y = map.view.screenZ(96, map.height);
                map.mouseClicked(x, y, 1);
                check(map.contextOpen(), "Waypoint context menu opens");
                map.mouseClicked(x + 15, y + 82, 0);
                check(NavigationClient.active() != null && NavigationClient.active().waypoint() == waypoint, "Map context binds existing waypoint to tracked quest");
                capture = "quest-navigation-map.png";
            }
            case 18 -> {
                mc.setScreen(null); mc.player.setYRot(0); mc.player.setXRot(20);
                var box = NavigationClient.trackerBounds();
                check(box.y() >= 150, "Tracker clears minimap coordinates");
                check(NavigationClient.distance(NavigationClient.active()).getString().contains("m"), "Live target distance replaces placeholder");
            }
            case 19 -> { capture = "quest-navigation.png"; }
            case 20 -> { mc.player.setYRot(180); mc.player.setXRot(0); }
            case 21 -> { capture = "quest-navigation-behind.png"; }
            case 22 -> {
                AtlasClient.waypoints().put(waypoint, "新的营地名称", 0, 96);
                int top = NavigationClient.trackerBounds().y();
                mc.options.guiScale().set(4); mc.resizeDisplay();
                check(Math.abs(NavigationClient.trackerBounds().y() - top) <= 2, "Tracker position remains stable at GUI scale 4");
                check(Math.abs(NavigationClient.hudScale() * mc.getWindow().getGuiScale() - 2) < .001, "Tracker text retains physical size");
            }
            case 23 -> {
                check(NavigationClient.active().name().equals("新的营地名称"), "Waypoint rename propagates to HUD");
                capture = "quest-navigation-scale4.png";
            }
            case 24 -> {
                AtlasClient.waypoints().remove(waypoint); NavigationClient.tick();
                check(NavigationClient.active() == null && NavigationClient.target(QuestClient.tracked()) == null, "Deleted waypoint clears navigation and quest binding");
                NavigationClient.bind(new NavigationClient.Target("minecraft:the_nether", 0, "异维度目标", 0, 0));
                check(!NavigationClient.sameDimension(NavigationClient.active()) && !NavigationClient.distance(NavigationClient.active()).getString().contains(" m"), "Other dimensions do not produce false distance");
                QuestClient.track(QuestScreen.PREVIEW.getFirst());
                check(NavigationClient.active() == null, "Untracking removes directional marker");
                NavigationClient.follow(new NavigationClient.Target(AtlasClient.dimension(), 0, "独立导航", 40, 0));
                check(QuestClient.tracked() == null && NavigationClient.active() != null, "Map navigation works without a quest");
                NavigationClient.reset();
                check(NavigationClient.active() == null, "Session reset clears destinations");
            }
            case 25 -> {
                mc.getWindow().setWidth(1920); mc.getWindow().setHeight(1080);
                mc.options.guiScale().set(3); mc.resizeDisplay(); mc.setScreen(new QuestScreen());
            }
            case 26 -> { capture = "quest-scale3.png"; }
            case 27 -> {
                finished = true; new StoryVerification(checks);
            }
        }
    }
    private void frame(RenderFrameEvent.Post event) {
        if (!hidden) {
            mc.getWindow().setWindowed(1600, 1000);
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow()); hidden = true;
        }
        if (capture == null) return;
        if (mc.getMainRenderTarget().width < 800 || mc.getMainRenderTarget().height < 450) {
            if (++captureRetries > 3) throw new AssertionError("Invalid hidden-client framebuffer dimensions");
            mc.getWindow().setWidth(1600); mc.getWindow().setHeight(1000); mc.resizeDisplay(); return;
        }
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            check(image.getWidth() >= 800 && image.getHeight() >= 450, "Screenshot has full framebuffer dimensions");
            if (capture.equals("quest-compact.png") || capture.equals("quest-scale3.png")) {
                double scale = (double) image.getWidth() / mc.screen.width; int bright = 0;
                for (int y = (int) (104 * scale); y < (int) (144 * scale); y++)
                    for (int x = (int) (382 * scale); x < (int) (650 * scale); x++) {
                        int pixel = image.getPixelRGBA(x, y);
                        if ((pixel & 255) > 185 && (pixel >> 8 & 255) > 185 && (pixel >> 16 & 255) > 185) bright++;
                    }
                check(bright > 100, "Scaled detail clipping preserves rendered objective text");
            }
            image.writeToFile(Path.of("../../output", capture));
        }
        catch (Exception e) { throw new RuntimeException(e); }
        capture = null;
    }
}
