package com.tamikip.atlas.data;

public final class AncientQuestTest {
    public static void main(String[] args) {
        var active = new AncientQuest(AncientQuest.ACTIVE, 100, -40, 200, 42);
        check(!active.reached(false, true, 42));
        check(!active.reached(true, false, 42));
        check(!active.reached(true, true, 43));
        check(active.reached(true, true, 42));
        check(!active.complete().reached(true, true, 42));
        check(active.complete().stage() == AncientQuest.COMPLETE);
        check(!AncientQuest.EMPTY.reached(true, true, 0));
        System.out.println("Ancient quest checks passed: 7");
    }
    private static void check(boolean value) { if (!value) throw new AssertionError("Ancient quest state"); }
}
