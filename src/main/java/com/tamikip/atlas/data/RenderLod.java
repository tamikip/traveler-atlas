package com.tamikip.atlas.data;

public record RenderLod(int span, int density) {
    public static RenderLod forDensity(double pixelsPerBlock) {
        int density = 1;
        while (density < pixelsPerBlock && density < 32) density *= 2;
        return new RenderLod(Math.min(density == 1 ? 256 : 128, 512 / density), density);
    }
}
