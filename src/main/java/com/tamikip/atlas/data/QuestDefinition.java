package com.tamikip.atlas.data;

import com.google.gson.*;
import java.util.*;

public record QuestDefinition(String id, Text title, Text chapter, Text objective, Text description,
    Text completedDescription, Text location, int category, int order, String icon, Goal goal,
    List<String> requires, List<Reward> rewards, int experience, String json) {
    public static final String ANCIENT = "traveler_atlas:ancient_city";
    public record Text(String value, boolean translated) {}
    public static final Set<String> TYPES = Set.of("preview", "structure", "position", "item_detect", "item_submit", "dimension", "biome", "advancement", "kill", "stat", "xp_detect", "xp_submit", "checkmark", "observe_block", "observe_entity", "block_break", "interact_block", "fluid_submit", "energy_submit", "custom");
    public record Goal(String type, String dimension, String structure, int x, int y, int z, int radius, String target, int count, String statType) {
        public boolean navigable() { return type.equals("structure") || type.equals("position"); }
        public boolean submission() { return type.endsWith("_submit") || type.equals("checkmark"); }
    }
    public record Reward(String item, int count) {}
    public boolean playable() { return !goal.type.equals("preview"); }
    public static String resource(String id) {
        if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.length() > 256) throw new IllegalArgumentException("Invalid resource ID: " + id);
        return id;
    }
    private static Text text(JsonObject o, String key, Text fallback) {
        if (!o.has(key)) { if (fallback != null) return fallback; throw new IllegalArgumentException("Missing " + key); }
        var value = o.get(key); boolean translated = value.isJsonObject();
        if (translated) value = value.getAsJsonObject().get("translate");
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Invalid text: " + key);
        String s = value.getAsString();
        if (s.length() > 4096) throw new IllegalArgumentException("Text too long: " + key);
        return new Text(s, translated);
    }
    private static int integer(JsonObject o, String key, int fallback, int min, int max) {
        if (!o.has(key)) return fallback;
        int value;
        try { value = o.get(key).getAsBigDecimal().intValueExact(); }
        catch (RuntimeException e) { throw new IllegalArgumentException("Expected integer: " + key, e); }
        if (value < min || value > max) throw new IllegalArgumentException("Out of range: " + key);
        return value;
    }
    private static String string(JsonObject o, String key, String fallback) { return o.has(key) ? o.get(key).getAsString() : fallback; }
    public static QuestDefinition parse(String id, String json) {
        try {
            resource(id); if (json.length() > 16000) throw new IllegalArgumentException("Quest exceeds 16000 characters");
            var o = JsonParser.parseString(json).getAsJsonObject();
            var goal = o.getAsJsonObject("goal"); if (goal == null) throw new IllegalArgumentException("Missing goal");
            String type = string(goal, "type", "");
            if (!TYPES.contains(type)) throw new IllegalArgumentException("Unknown goal type: " + type);
            String structure = type.equals("structure") ? resource(goal.get("structure").getAsString()) : "";
            String key = switch (type) {
                case "item_detect", "item_submit" -> "item";
                case "biome" -> "biome";
                case "advancement" -> "advancement";
                case "kill", "observe_entity" -> "entity";
                case "block_break", "interact_block", "observe_block" -> "block";
                case "fluid_submit" -> "fluid";
                case "stat" -> "stat";
                case "custom" -> "detector";
                default -> "";
            };
            String match = key.isEmpty() ? "" : goal.get(key).getAsString();
            if (!match.isEmpty()) resource(match.startsWith("#") ? match.substring(1) : match);
            if ((type.equals("advancement") || type.equals("stat") || type.equals("custom")) && match.startsWith("#")) throw new IllegalArgumentException("Tags unsupported for " + type);
            if (type.equals("position") && (!goal.has("x") || !goal.has("y") || !goal.has("z"))) throw new IllegalArgumentException("Position requires x, y, z");
            var target = new Goal(type, resource(string(goal, "dimension", "minecraft:overworld")), structure,
                integer(goal, "x", 0, -29999984, 29999984), integer(goal, "y", 0, -2032, 2031), integer(goal, "z", 0, -29999984, 29999984),
                integer(goal, "radius", type.equals("structure") ? 100 : 8, 1, type.equals("structure") ? 100 : 256), match,
                integer(goal, "count", 1, 1, 1000000), resource(string(goal, "stat_type", "minecraft:custom")));
            var requirements = new ArrayList<String>();
            if (o.has("requires")) for (var value : o.getAsJsonArray("requires")) requirements.add(resource(value.getAsString()));
            if (requirements.size() > 32) throw new IllegalArgumentException("Too many prerequisites");
            var rewards = new ArrayList<Reward>();
            if (o.has("rewards")) for (var value : o.getAsJsonArray("rewards")) {
                var reward = value.getAsJsonObject(); rewards.add(new Reward(resource(reward.get("item").getAsString()), integer(reward, "count", 1, 1, 64)));
            }
            if (rewards.size() > 6) throw new IllegalArgumentException("At most six item rewards");
            var title = text(o, "title", null); var description = text(o, "description", new Text("", false));
            return new QuestDefinition(id, title, text(o, "chapter", new Text("", false)), text(o, "objective", title), description,
                text(o, "completed_description", description), text(o, "location", new Text("", false)), integer(o, "category", 0, 0, 3),
                integer(o, "order", 0, -10000, 10000), resource(string(o, "icon", "minecraft:book")), target,
                List.copyOf(requirements), List.copyOf(rewards), integer(o, "experience", 0, 0, 100000), o.toString());
        } catch (RuntimeException e) { throw new IllegalArgumentException("Invalid quest " + id + ": " + e.getMessage(), e); }
    }
    public static void validate(Map<String, QuestDefinition> all) {
        if (all.size() > 128 || all.values().stream().mapToInt(q -> q.json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).sum() > 400000)
            throw new IllegalArgumentException("Quest catalog exceeds sync limits");
        var done = new HashSet<String>(); var visiting = new HashSet<String>();
        for (var id : all.keySet()) visit(id, all, done, visiting);
    }
    private static void visit(String id, Map<String, QuestDefinition> all, Set<String> done, Set<String> visiting) {
        if (done.contains(id)) return;
        var q = all.get(id); if (q == null) throw new IllegalArgumentException("Missing prerequisite: " + id);
        if (!visiting.add(id)) throw new IllegalArgumentException("Cyclic prerequisites: " + id);
        for (String required : q.requires) {
            var dependency = all.get(required);
            if (dependency != null && !dependency.playable()) throw new IllegalArgumentException("Preview cannot be prerequisite: " + required);
            visit(required, all, done, visiting);
        }
        visiting.remove(id); done.add(id);
    }
}
