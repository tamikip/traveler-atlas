package com.tamikip.atlas.data;

import java.util.*;

public final class RegionArrival {
    public static final int STABLE_TICKS = 20, DURATION = 100, COOLDOWN = 200;
    private final Map<String, Long> shown = new LinkedHashMap<>();
    private String candidate, confirmed, current;
    private int stable, age;
    private long ticks;
    public void tick(String region, boolean visible) {
        ticks++;
        if (visible && current != null && ++age >= DURATION) { current = null; age = 0; }
        if (region == null) { candidate = null; stable = 0; return; }
        if (!region.equals(candidate)) { candidate = region; stable = 1; }
        else stable = Math.min(STABLE_TICKS, stable + 1);
        if (stable < STABLE_TICKS || region.equals(confirmed)) return;
        confirmed = region;
        if (ticks - shown.getOrDefault(region, -(long) COOLDOWN) < COOLDOWN) { current = null; age = 0; return; }
        shown.remove(region); shown.put(region, ticks);
        if (shown.size() > 64) shown.remove(shown.keySet().iterator().next());
        current = region; age = 0;
    }
    public String current() { return current; }
    public int age() { return age; }
    public float alpha(float partial) { return Math.clamp(Math.min((age + partial) / 12f, (DURATION - age - partial) / 20f), 0, 1); }
    public void clear() { shown.clear(); candidate = confirmed = current = null; stable = age = 0; ticks = 0; }
}
