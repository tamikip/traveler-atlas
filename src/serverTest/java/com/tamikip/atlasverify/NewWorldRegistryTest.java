package com.tamikip.atlasverify;

import com.google.gson.JsonParser;
import com.mojang.serialization.Lifecycle;
import com.tamikip.atlas.QuestDefinitions;
import com.tamikip.atlas.data.QuestDefinition;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Map;

final class NewWorldRegistryTest {
    static void run(MinecraftServer server) throws Exception {
        var access = server.registryAccess();
        var quest = QuestDefinitions.all.get(QuestDefinition.ANCIENT);
        if (quest == null) throw new AssertionError("Built-in ancient city quest missing");
        var dimensions = new MappedRegistry<LevelStem>(Registries.LEVEL_STEM, Lifecycle.stable());
        var registries = new ArrayList<Registry<?>>();
        access.registries().filter(e -> !e.key().equals(Registries.LEVEL_STEM)).forEach(e -> registries.add(e.value()));
        registries.add(dimensions);
        validate(quest, new RegistryAccess.ImmutableRegistryAccess(registries));
        Registry.register(dimensions, ResourceKey.create(Registries.LEVEL_STEM, ResourceLocation.parse("test:custom")),
            access.registryOrThrow(Registries.LEVEL_STEM).get(ResourceLocation.parse("minecraft:overworld")));
        dimensions.freeze();
        var creation = new RegistryAccess.ImmutableRegistryAccess(registries);
        validate(quest, creation);
        var json = JsonParser.parseString(quest.json()).getAsJsonObject();
        json.getAsJsonObject("goal").addProperty("dimension", "test:missing");
        var invalid = QuestDefinition.parse("test:invalid", json.toString());
        reject(() -> validate(invalid, access), "Unknown dimension");
        json.addProperty("icon", "test:missing");
        reject(() -> validate(QuestDefinition.parse("test:bad_icon", json.toString()), creation), "Unknown icon");
        var previous = QuestDefinitions.all;
        try {
            QuestDefinitions.all = Map.of(invalid.id(), invalid);
            reject(() -> QuestDefinitions.class.getMethod("starting", ServerAboutToStartEvent.class)
                .invoke(null, new ServerAboutToStartEvent(server)), "Unknown dimension");
        } finally { QuestDefinitions.all = previous; }
        System.out.println("NEW_WORLD_REGISTRY_PASS 5 checks");
    }
    private static void validate(QuestDefinition quest, RegistryAccess access) throws Exception {
        var method = QuestDefinitions.class.getDeclaredMethod("validateRegistries", QuestDefinition.class, RegistryAccess.class);
        method.setAccessible(true);
        method.invoke(null, quest, access);
    }
    private static void reject(Check action, String message) throws Exception {
        try { action.run(); }
        catch (InvocationTargetException error) {
            if (error.getCause() instanceof IllegalArgumentException && error.getCause().getMessage().contains(message)) return;
            throw error;
        }
        throw new AssertionError("Expected rejection: " + message);
    }
    private interface Check { void run() throws Exception; }
}
