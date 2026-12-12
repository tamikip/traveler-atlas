package com.tamikip.atlas.data;

public final class FogPaint {
    public static final int PERIOD = 2048;
    private FogPaint() {}
    public static int color(double worldX, double worldZ) {
        double x = worldX / PERIOD, z = worldZ / PERIOD;
        double warpX = noise(x, z, 16, 11) - .5, warpZ = noise(x, z, 16, 37) - .5;
        double u = x + warpX * .015, v = z + warpZ * .015;
        double field = noise(u, v, 8, 83) * .2 + noise(u, v, 32, 131) * .38
            + noise(u, v, 64, 197) * .22 + noise(u, v, 128, 251) * .13 + noise(u, v, 256, 307) * .07;
        int shade = mix(0x254842, 0x486C63, noise(x, z, 4, 419));
        return 0xFF000000 | mix(shade, 0xA7BAB0, smooth((field - .38) / .31) * .85);
    }
    public static double reveal(double distance, double worldX, double worldZ) {
        if (distance >= 32) return 1;
        if (distance <= 0) return 0;
        double cloud = noise(worldX / PERIOD, worldZ / PERIOD, 64, 521);
        return smooth((distance - 2 - cloud * 3) / (21 + cloud * 5));
    }
    public static double[] distances(boolean[] known, int width, double step, double limit) {
        int height = known.length / width;
        double[] result = new double[known.length];
        for (int i = 0; i < known.length; i++) result[i] = known[i] ? limit : 0;
        double diagonal = step * Math.sqrt(2);
        for (int z = 0; z < height; z++) for (int x = 0; x < width; x++) {
            int at = z * width + x;
            if (x > 0) result[at] = Math.min(result[at], result[at - 1] + step);
            if (z > 0) {
                result[at] = Math.min(result[at], result[at - width] + step);
                if (x > 0) result[at] = Math.min(result[at], result[at - width - 1] + diagonal);
                if (x + 1 < width) result[at] = Math.min(result[at], result[at - width + 1] + diagonal);
            }
        }
        for (int z = height - 1; z >= 0; z--) for (int x = width - 1; x >= 0; x--) {
            int at = z * width + x;
            if (x + 1 < width) result[at] = Math.min(result[at], result[at + 1] + step);
            if (z + 1 < height) {
                result[at] = Math.min(result[at], result[at + width] + step);
                if (x > 0) result[at] = Math.min(result[at], result[at + width - 1] + diagonal);
                if (x + 1 < width) result[at] = Math.min(result[at], result[at + width + 1] + diagonal);
            }
        }
        return result;
    }
    private static double noise(double x, double z, int cells, int salt) {
        x *= cells; z *= cells;
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = smooth(x - ix), fz = smooth(z - iz);
        double a = hash(ix, iz, cells, salt), b = hash(ix + 1, iz, cells, salt);
        double c = hash(ix, iz + 1, cells, salt), d = hash(ix + 1, iz + 1, cells, salt);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }
    private static double hash(int x, int z, int cells, int salt) {
        int h = (x & cells - 1) * 0x1F123BB5 ^ (z & cells - 1) * 0x5F356495 ^ salt * 0x6C8E9CF5;
        h ^= h >>> 16; h *= 0x7FEB352D; h ^= h >>> 15; h *= 0x846CA68B; h ^= h >>> 16;
        return (h & 0x7FFFFFFF) / 2147483647.0;
    }
    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1); return t * t * (3 - 2 * t);
    }
    private static int mix(int a, int b, double weight) {
        int r = (int) Math.round((a >> 16 & 255) * (1 - weight) + (b >> 16 & 255) * weight);
        int g = (int) Math.round((a >> 8 & 255) * (1 - weight) + (b >> 8 & 255) * weight);
        int blue = (int) Math.round((a & 255) * (1 - weight) + (b & 255) * weight);
        return r << 16 | g << 8 | blue;
    }
}
