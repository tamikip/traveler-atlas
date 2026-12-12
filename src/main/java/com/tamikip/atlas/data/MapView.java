package com.tamikip.atlas.data;

public final class MapView {
    public static final double MIN_SCALE = .08, MAX_SCALE = 4;
    public double x, z, scale;
    public MapView(double x, double z, double scale) { this.x = x; this.z = z; this.scale = scale; }
    public double worldX(double screen, int width) { return x + (screen - width / 2.0) / scale; }
    public double worldZ(double screen, int height) { return z + (screen - height / 2.0) / scale; }
    public int screenX(double world, int width) { return (int) Math.round((world - x) * scale + width / 2.0); }
    public int screenZ(double world, int height) { return (int) Math.round((world - z) * scale + height / 2.0); }
    public void zoom(double factor, double mouseX, double mouseY, int width, int height) {
        double anchorX = worldX(mouseX, width), anchorZ = worldZ(mouseY, height);
        scale = Math.clamp(scale * factor, MIN_SCALE, MAX_SCALE);
        x += anchorX - worldX(mouseX, width); z += anchorZ - worldZ(mouseY, height);
    }
}
