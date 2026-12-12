package com.tamikip.atlas.data;

import java.util.ArrayDeque;

public final class QuestNotices {
    public static final int DURATION = 110;
    public record Notice(String questId, boolean completed) {}
    private final ArrayDeque<Notice> pending = new ArrayDeque<>();
    private Notice current;
    private int age;
    public void show(Notice notice) {
        if (notice.equals(current) || pending.contains(notice)) return;
        if (current == null) { current = notice; age = 0; }
        else if (pending.size() < 8) pending.addLast(notice);
    }
    public void tick(boolean visible) {
        if (visible && current != null && ++age >= DURATION) { current = pending.pollFirst(); age = 0; }
    }
    public float alpha(float partial) { return Math.clamp(Math.min((age + partial) / 12f, (DURATION - age - partial) / 16f), 0, 1); }
    public Notice current() { return current; }
    public int age() { return age; }
    public int pending() { return pending.size(); }
    public void clear() { pending.clear(); current = null; age = 0; }
}
