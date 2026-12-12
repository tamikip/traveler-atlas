package com.tamikip.atlas.data;

public final class QuestNoticesTest {
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    public static void main(String[] args) {
        var notices = new QuestNotices();
        var start = new QuestNotices.Notice("one", false);
        var done = new QuestNotices.Notice("one", true);
        notices.show(start); notices.show(start); notices.show(done); notices.show(done);
        check(notices.pending() == 1, "Duplicate lifecycle events deduplicated");
        check(notices.alpha(0) == 0, "Starts transparent");
        for (int i = 0; i < 20; i++) notices.tick(false);
        check(notices.age() == 0, "Hidden presentation does not expire");
        for (int i = 0; i < 20; i++) notices.tick(true);
        check(notices.alpha(0) == 1, "Fully visible after fade in");
        for (int i = 20; i < QuestNotices.DURATION; i++) notices.tick(true);
        check(done.equals(notices.current()), "Completion follows start in order");
        for (int i = 0; i < QuestNotices.DURATION; i++) notices.tick(true);
        check(notices.current() == null, "Banner expires without retaining old quest");
        notices.show(start); notices.show(done); notices.clear();
        check(notices.current() == null && notices.pending() == 0, "Logout clears active and queued notices");
        System.out.println("Quest notice lifecycle checks passed");
    }
}
