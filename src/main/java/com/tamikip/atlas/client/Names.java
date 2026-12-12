package com.tamikip.atlas.client;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

public final class Names {
    public static Component biome(String id) { return translated("biome", id); }
    public static Component region(String id) {
        return id.startsWith("rpgworld:") && id.contains("/") ? translated("realm", id.substring(0, id.indexOf('/'))) : biome(id);
    }
    public static Component regionDescription(String id) {
        return id.startsWith("rpgworld:") && id.contains("/") ? Component.translatable("atlas.realm.description") : biomeDescription(id);
    }
    public static Component biomeDescription(String id) {
        String key = "atlas.biome." + id.replace(':', '.') + ".description";
        return Component.translatable(I18n.exists(key) ? key : "atlas.biome.description.pending");
    }
    public static Component structure(String id) {
        String own = "atlas.structure." + id.replace(':', '.');
        if (I18n.exists(own)) return Component.translatable(own);
        return translated("structure", id);
    }
    public static Component dimension(String id) { return translated("dimension", id); }
    private static Component translated(String prefix, String id) {
        String key = prefix + "." + id.replace(':', '.');
        if (I18n.exists(key)) return Component.translatable(key);
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
        var name = new StringBuilder();
        for (String word : path.split(" ")) if (!word.isEmpty()) name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(' ');
        return Component.literal(name.toString().strip());
    }
}
