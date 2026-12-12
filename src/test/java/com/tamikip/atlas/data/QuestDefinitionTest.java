package com.tamikip.atlas.data;

import java.util.Map;

public final class QuestDefinitionTest {
    private static int checks;
    private static void check(boolean value) { if (!value) throw new AssertionError(); checks++; }
    private static void invalid(String json) {
        try { QuestDefinition.parse("test:quest", json); throw new AssertionError("Invalid definition accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    public static void main(String[] args) {
        String position = "{\"title\":\"Arrival\",\"goal\":{\"type\":\"position\",\"x\":10,\"y\":-37,\"z\":20,\"radius\":8},\"rewards\":[{\"item\":\"minecraft:diamond\",\"count\":2}],\"experience\":25}";
        var q = QuestDefinition.parse("test:quest", position);
        check(q.goal().type().equals("position") && q.goal().y() == -37);
        check(q.rewards().getFirst().count() == 2 && q.experience() == 25);
        check(!q.title().translated() && q.title().value().equals("Arrival"));
        check(QuestDefinition.parse(q.id(), q.json()).goal().equals(q.goal()));
        invalid("{\"title\":\"Bad\",\"goal\":{\"type\":\"arbitrary_command\"}}");
        invalid(position.replace("\"radius\":8", "\"radius\":0"));
        invalid(position.replace("\"count\":2", "\"count\":-1"));
        invalid(position.replace("minecraft:diamond", "BAD ID"));
        invalid(position.replace("\"x\":10", "\"x\":1.5"));
        var dependent = QuestDefinition.parse("test:next", position.replace("\"title\":", "\"requires\":[\"test:quest\"],\"title\":"));
        QuestDefinition.validate(Map.of(q.id(), q, dependent.id(), dependent)); checks++;
        try { QuestDefinition.validate(Map.of(dependent.id(), dependent)); throw new AssertionError("Missing prerequisite accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        var cyclic = QuestDefinition.parse(q.id(), position.replace("\"title\":", "\"requires\":[\"test:next\"],\"title\":"));
        try { QuestDefinition.validate(Map.of(q.id(), cyclic, dependent.id(), dependent)); throw new AssertionError("Cycle accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        System.out.println("Quest definition checks passed: " + checks);
    }
}
