package com.tamikip.atlas.data;

public final class NavigationMath {
    public record Box(int x, int y, int w, int h) {
        public boolean overlaps(Box b) { return x < b.x + b.w && x + w > b.x && y < b.y + b.h && y + h > b.y; }
    }
    public record Indicator(double x, double y, double angle, boolean edge) {}
    public static double distance(double x, double z, double targetX, double targetZ) { return Math.hypot(targetX - x, targetZ - z); }
    public static Box tracker(int width, int height, Box map) {
        int w = Math.min(224, width - 20), h = 36, x = 10, y = 16;
        if (map != null && new Box(x, y, w, h).overlaps(map)) {
            y = map.y + map.h + 8;
            if (y + h > height - 60) {
                x = map.x + map.w + 10; y = 16; w = Math.min(w, width - x - 10);
                if (w < 100) { x = 10; w = Math.min(224, width - 20); y = Math.max(16, map.y - h - 8); }
            }
        }
        return new Box(x, Math.min(y, height - h - 8), w, h);
    }
    public static Indicator project(double clipX, double clipY, double clipW, int width, int height) {
        return project(clipX, clipY, clipW, width, height, 64);
    }
    public static Indicator project(double clipX, double clipY, double clipW, int width, int height, int bottomInset) {
        double cx = width / 2.0, cy = height / 2.0;
        double dx = clipX / Math.max(.0001, Math.abs(clipW)) * cx;
        double dy = -clipY / Math.max(.0001, Math.abs(clipW)) * cy;
        double rx = Math.max(1, cx - 36), top = Math.max(1, cy - 36), bottom = Math.max(1, cy - bottomInset);
        boolean edge = clipW <= 0 || Math.abs(dx) > rx || dy < -top || dy > bottom;
        if (edge) {
            if (Math.abs(dx) + Math.abs(dy) < .0001) dy = bottom;
            double ratio = Math.max(Math.abs(dx) / rx, Math.abs(dy) / (dy < 0 ? top : bottom));
            dx /= ratio; dy /= ratio;
        }
        return new Indicator(Math.clamp(cx + dx, cx - rx, cx + rx), Math.clamp(cy + dy, cy - top, cy + bottom), Math.atan2(dy, dx), edge);
    }
}
