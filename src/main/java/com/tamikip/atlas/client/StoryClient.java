package com.tamikip.atlas.client;

import com.tamikip.atlas.*;
import com.tamikip.atlas.data.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class StoryClient {
    private static Map<String, QuestDefinition> definitions = Map.of();
    private static final Map<String, AncientQuest> states = new HashMap<>();
    private static boolean initialized;
    private static int ticks;
    public static QuestDefinition definition(String id) { return definitions.get(id); }
    public static Component text(QuestDefinition.Text text) { return text.translated() ? Component.translatable(text.value()) : Component.literal(text.value()); }
    public static AncientQuest state() { return state(QuestDefinition.ANCIENT); }
    public static AncientQuest state(String id) { return states.getOrDefault(id, AncientQuest.EMPTY); }
    public static boolean isStory(QuestScreen.Entry quest) { return quest != null && definition(quest.id()) != null && definition(quest.id()).playable(); }
    public static boolean supported() { var c = Minecraft.getInstance().getConnection(); return c != null && c.hasChannel(QuestPackets.Catalog.TYPE); }
    public static void reset() { definitions = Map.of(); states.clear(); QuestScreen.install(List.of()); initialized = false; ticks = 0; }
    public static void tick() { if (!initialized && ++ticks % 40 == 0 && supported()) request(false); }
    public static void request(boolean accept) { request(accept ? QuestDefinition.ANCIENT : "", accept); }
    public static void request(String id, boolean accept) {
        if (!supported()) return;
        if (accept && state(id).stage() != AncientQuest.ACTIVE) { states.put(id, new AncientQuest(AncientQuest.SEARCHING, 0, 0, 0, 0)); refresh(); }
        PacketDistributor.sendToServer(new QuestPackets.Request(id, accept));
    }
    public static void receive(QuestPackets.Catalog packet) {
        boolean first = !initialized; initialized = true;
        String tracked = QuestClient.tracked() == null ? "" : QuestClient.tracked().id();
        for (var entry : QuestScreen.entries()) if (isStory(entry) || !packet.definitions().containsKey(entry.id())) NavigationClient.assign(entry, null);
        definitions = packet.definitions(); states.clear(); states.putAll(packet.states());
        QuestScreen.install(definitions.values().stream().sorted(Comparator.comparingInt(QuestDefinition::order).thenComparing(QuestDefinition::id))
            .map(q -> new QuestScreen.Entry(q.id(), q.category(), q.order(), BuiltInRegistries.ITEM.get(ResourceLocation.parse(q.icon())))).toList());
        QuestClient.notices().clear();
        var entry = QuestScreen.find(tracked);
        if (!tracked.isEmpty() && (entry == null || (isStory(entry) && state(tracked).stage() != AncientQuest.ACTIVE))) QuestClient.clearTracking();
        else if (QuestClient.tracked() != null) { QuestClient.clearTracking(); QuestClient.track(entry); }
        for (var q : QuestScreen.entries()) updateTarget(q);
        if (first && QuestClient.tracked() == null) QuestScreen.entries().stream().filter(q -> isStory(q) && state(q.id()).stage() == AncientQuest.ACTIVE).findFirst().ifPresent(QuestClient::track);
        refresh();
    }
    private static void updateTarget(QuestScreen.Entry entry) {
        var q = definition(entry.id()); var state = state(entry.id());
        if (q != null && q.playable()) NavigationClient.assign(entry, state.stage() == AncientQuest.ACTIVE && q.goal().navigable()
            ? new NavigationClient.Target(q.goal().dimension(), 0, text(q.location()).getString(), state.x(), state.z(), state.y()) : null);
    }
    public static void receive(QuestPackets.State packet) {
        var entry = QuestScreen.find(packet.id()); if (entry == null) return;
        states.put(packet.id(), packet.quest()); updateTarget(entry);
        if (packet.notice() == 1) QuestClient.showStarted(entry);
        else if (packet.notice() == 2) QuestClient.showCompleted(entry);
        refresh();
    }
    private static void refresh() { if (Minecraft.getInstance().screen instanceof QuestScreen screen) screen.refreshState(); }
    public static boolean unlocked(QuestScreen.Entry entry) { return definition(entry.id()).requires().stream().allMatch(id -> state(id).stage() == AncientQuest.COMPLETE); }
    public static String action(QuestScreen.Entry entry) {
        if (!supported()) return "quest.ancient.unsupported";
        if (!unlocked(entry)) return "quest.locked";
        return switch (state(entry.id()).stage()) {
            case AncientQuest.SEARCHING -> "quest.searching";
            case AncientQuest.ACTIVE -> definition(entry.id()).goal().submission() ? "quest.submit" : QuestClient.tracked() != null && QuestClient.tracked().id().equals(entry.id()) ? "quest.untrack" : "quest.track";
            case AncientQuest.COMPLETE -> "quest.ancient.done";
            case AncientQuest.NOT_FOUND -> "quest.ancient.retry";
            default -> "quest.ancient.accept";
        };
    }
    public static Component description(QuestScreen.Entry entry) {
        var q = definition(entry.id());
        Component text = switch (state(entry.id()).stage()) {
            case AncientQuest.SEARCHING -> Component.translatable("quest.search_description");
            case AncientQuest.COMPLETE -> text(q.completedDescription());
            case AncientQuest.NOT_FOUND -> Component.translatable("quest.not_found");
            default -> text(q.description());
        };
        if (!unlocked(entry)) for (var id : q.requires()) {
            if (state(id).stage() != AncientQuest.COMPLETE) text = text.copy().append("\n").append(Component.translatable("quest.requires", text(definition(id).title())));
        }
        return text;
    }
    public static Component progress(QuestScreen.Entry entry) {
        var q = definition(entry.id()); var state = state(entry.id());
        return Component.literal((state.stage() == AncientQuest.COMPLETE ? q.goal().count() : state.progress()) + " / " + q.goal().count());
    }
}
