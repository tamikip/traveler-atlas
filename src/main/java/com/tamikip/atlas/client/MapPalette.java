package com.tamikip.atlas.client;

import net.minecraft.world.level.biome.Biome;

public final class MapPalette {
    public static int color(String name, Biome biome) {
        int nether = com.tamikip.atlas.data.Cartography.netherColor(name);
        if (nether != 0) return nether;
        if (!name.startsWith("minecraft:")) return biome.getGrassColor(0, 0) & 0xFFFFFF;
        if (name.contains("frozen_ocean") || name.contains("frozen_river")) return 0x81ADB3;
        if (name.contains("deep_") && name.contains("ocean")) return 0x245D70;
        if (name.contains("ocean")) return name.contains("warm") ? 0x3F969B : 0x327F90;
        if (name.contains("river")) return 0x438F99;
        if (name.contains("beach")) return 0xD5C898;
        if (name.contains("desert")) return 0xD8BC79;
        if (name.contains("badlands")) return 0xB9845D;
        if (name.contains("cherry")) return 0xC4A1AB;
        if (name.contains("snow") || name.contains("frozen") || name.contains("ice_spikes")) return 0xCFDAD2;
        if (name.contains("peak") || name.contains("stony") || name.contains("windswept")) return 0x9EA293;
        if (name.contains("dark_forest")) return 0x4D715D;
        if (name.contains("jungle")) return 0x658E57;
        if (name.contains("mangrove")) return 0x5C7865;
        if (name.contains("swamp")) return 0x748363;
        if (name.contains("birch")) return 0xA0B779;
        if (name.contains("taiga")) return 0x729884;
        if (name.contains("forest")) return 0x76955F;
        if (name.contains("savanna")) return 0xA8AF70;
        if (name.contains("meadow")) return 0xACBE83;
        if (name.contains("plains")) return 0x98AF71;
        if (name.contains("mushroom")) return 0xA58D9B;
        if (name.contains("end") || name.contains("void")) return 0xE5DFA6;
        int grass = biome.getGrassColor(0, 0);
        return mix(grass, 0xADA27E, .45);
    }
    public static boolean water(int color) { return com.tamikip.atlas.data.Cartography.isWater(color); }
    public static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}
