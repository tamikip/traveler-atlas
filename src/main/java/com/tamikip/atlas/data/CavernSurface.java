package com.tamikip.atlas.data;

import java.util.function.IntPredicate;

public final class CavernSurface {
    public static int find(int minY, int topY, IntPredicate solid) {
        int clearance = 0, openSurface = minY - 1;
        boolean enteredRoof = false;
        for (int y = topY; y >= minY; y--) {
            if (!solid.test(y)) { clearance++; continue; }
            if (!enteredRoof) {
                enteredRoof = true;
                if (clearance >= 3) openSurface = y;
            } else if (clearance >= 3) return y;
            clearance = 0;
        }
        return openSurface;
    }
}
