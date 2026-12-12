package com.tamikip.atlas.data;

public final class NavigationTest {
    private static int checks;
    private static void check(boolean value) { if (!value) throw new AssertionError("Navigation check " + checks); checks++; }
    public static void main(String[] args) {
        var center = NavigationMath.project(0, 0, 1, 800, 500);
        check(!center.edge() && center.x() == 400 && center.y() == 250);
        var right = NavigationMath.project(4, 0, 1, 800, 500);
        check(right.edge() && right.x() == 764 && right.y() == 250);
        var behind = NavigationMath.project(0, 0, -1, 800, 500);
        check(behind.edge() && behind.y() == 436);
        var left = NavigationMath.project(-1, 0, -1, 800, 500);
        check(left.edge() && Math.abs(left.x() - 36) < .00001);
        var near = NavigationMath.project(1, 2, 0, 320, 240);
        check(Double.isFinite(near.x()) && near.x() >= 36 && near.y() >= 36);
        var map = new NavigationMath.Box(4, 4, 130, 155);
        var hud = NavigationMath.tracker(800, 500, map);
        check(hud.y() >= map.y() + map.h() + 8 && !hud.overlaps(map));
        var compact = NavigationMath.tracker(400, 250, new NavigationMath.Box(4, 4, 130, 190));
        check(!compact.overlaps(new NavigationMath.Box(4, 4, 130, 190)) && compact.y() + compact.h() <= 190);
        var moved = NavigationMath.tracker(800, 500, new NavigationMath.Box(650, 4, 130, 155));
        check(moved.x() == 10 && moved.y() == 16);
        check(NavigationMath.distance(0, 0, 3, 4) == 5);
        var largeGui = NavigationMath.project(0, 0, -1, 800, 500, 156);
        check(largeGui.y() + 36 <= 500 - 120);
        System.out.println("Navigation checks passed: " + checks);
    }
}
