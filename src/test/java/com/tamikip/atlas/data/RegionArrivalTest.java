package com.tamikip.atlas.data;

public final class RegionArrivalTest {
    private static int checks;
    private static final String A = "rpgworld:kingdom/0/0", B = "rpgworld:kingdom/1/0";
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); checks++; }
    private static void stay(RegionArrival arrival, String id, int ticks, boolean visible) {
        for (int i = 0; i < ticks; i++) arrival.tick(id, visible);
    }
    public static void main(String[] args) {
        var arrival = new RegionArrival();
        stay(arrival, A, RegionArrival.STABLE_TICKS - 1, true);
        check(arrival.current() == null, "A brief visit does not trigger a banner");
        arrival.tick(A, true);
        check(A.equals(arrival.current()), "Stable entry shows the complete plate ID");
        check(arrival.alpha(0) == 0, "Entry begins transparent");
        stay(arrival, A, 15, true);
        check(arrival.alpha(0) == 1, "Entry fades to full visibility");
        int age = arrival.age(); stay(arrival, A, 40, false);
        check(arrival.age() == age, "Hidden HUD does not consume the presentation");
        stay(arrival, A, 15, true);
        check(arrival.age() == age + 15, "Remaining in the same plate never restarts the banner");
        stay(arrival, A, RegionArrival.DURATION - arrival.age() - 10, true);
        check(arrival.alpha(0) > 0 && arrival.alpha(0) < 1, "Entry fades out before expiry");
        stay(arrival, A, 10, true);
        check(arrival.current() == null, "Entry disappears after its duration");
        stay(arrival, B, RegionArrival.STABLE_TICKS, true);
        check(B.equals(arrival.current()), "Adjacent plates with the same realm name are distinct");
        stay(arrival, A, RegionArrival.STABLE_TICKS, true);
        check(arrival.current() == null, "Quick boundary reversal suppresses repeat and stale titles");
        stay(arrival, A, RegionArrival.COOLDOWN, true);
        check(arrival.current() == null, "Cooldown expiry alone does not replay a title");
        stay(arrival, B, RegionArrival.STABLE_TICKS, true); stay(arrival, A, RegionArrival.STABLE_TICKS, true);
        check(A.equals(arrival.current()), "A later genuine reentry shows the region again");
        arrival.clear();
        check(arrival.current() == null && arrival.age() == 0, "Session reset clears presentation state");
        for (int i = 0; i < 30; i++) { arrival.tick(A, true); arrival.tick(B, true); }
        check(arrival.current() == null, "Repeated boundary jitter never triggers entry");
        stay(arrival, A, RegionArrival.STABLE_TICKS - 1, true); arrival.tick(null, true); arrival.tick(A, true);
        check(arrival.current() == null, "Unavailable region data interrupts unstable detection");
        stay(arrival, A, RegionArrival.STABLE_TICKS - 1, true);
        check(A.equals(arrival.current()), "Detection resumes when the layout is available");
        arrival.clear(); stay(arrival, A, RegionArrival.STABLE_TICKS, true);
        check(A.equals(arrival.current()), "A new session does not inherit old cooldowns");
        System.out.println("Region arrival checks passed: " + checks);
    }
}
