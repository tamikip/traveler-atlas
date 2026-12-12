package com.tamikip.atlas;

import com.google.gson.JsonParser;
import com.tamikip.atlas.data.QuestDefinition;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.util.*;

public final class QuestDefinitions {
    public static volatile Map<String, QuestDefinition> all = Map.of();
    public static void starting(ServerAboutToStartEvent event) {
        for (var quest : all.values()) validateRegistries(quest, event.getServer().registryAccess());
    }
    public static void register(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) manager -> {
            var next = new TreeMap<String, QuestDefinition>();
            String prefix = "traveler_atlas/quests/";
            for (var entry : manager.listResources("traveler_atlas/quests", p -> p.getPath().endsWith(".json")).entrySet()) {
                String path = entry.getKey().getPath();
                String id = entry.getKey().getNamespace() + ":" + path.substring(prefix.length(), path.length() - 5);
                try (var reader = entry.getValue().openAsReader()) {
                    var json = JsonParser.parseReader(reader).getAsJsonObject();
                    if (json.has("enabled") && !json.get("enabled").getAsBoolean()) continue;
                    var definition = QuestDefinition.parse(id, json.toString()); validateRegistries(definition, event.getRegistryAccess()); next.put(id, definition);
                } catch (Exception e) { throw new IllegalArgumentException("Cannot load quest " + id, e); }
            }
            QuestDefinition.validate(next); all = Collections.unmodifiableMap(next);
        });
    }
    private static void validateRegistries(QuestDefinition q, RegistryAccess access) {
        if (!BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(q.icon()))) throw new IllegalArgumentException("Unknown icon " + q.icon());
        for (var reward : q.rewards())
            if (reward.item().equals("minecraft:air") || !BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(reward.item()))) throw new IllegalArgumentException("Unknown reward " + reward.item());
        if (!q.playable()) return;
        var dimensions = access.registryOrThrow(Registries.LEVEL_STEM);
        // The creation screen has only datapack dimensions; preset dimensions are baked before server startup.
        if (dimensions.containsKey(ResourceLocation.withDefaultNamespace("overworld")) && !dimensions.containsKey(ResourceLocation.parse(q.goal().dimension())))
            throw new IllegalArgumentException("Unknown dimension " + q.goal().dimension());
        if (q.goal().type().equals("structure") && !access.registryOrThrow(Registries.STRUCTURE).containsKey(ResourceLocation.parse(q.goal().structure()))) throw new IllegalArgumentException("Unknown structure " + q.goal().structure());
        net.minecraft.core.Registry<?> registry = switch (q.goal().type()) {
            case "item_detect", "item_submit" -> BuiltInRegistries.ITEM;
            case "biome" -> access.registryOrThrow(Registries.BIOME);
            case "kill", "observe_entity" -> BuiltInRegistries.ENTITY_TYPE;
            case "observe_block", "block_break", "interact_block" -> BuiltInRegistries.BLOCK;
            case "fluid_submit" -> BuiltInRegistries.FLUID;
            case "stat" -> {
                var type = BuiltInRegistries.STAT_TYPE.get(ResourceLocation.parse(q.goal().statType()));
                if (type == null) throw new IllegalArgumentException("Unknown stat type " + q.goal().statType());
                yield type.getRegistry();
            }
            default -> null;
        };
        if (registry != null && !q.goal().target().startsWith("#") && !registry.containsKey(ResourceLocation.parse(q.goal().target())))
            throw new IllegalArgumentException("Unknown goal target " + q.goal().target());
    }
}
