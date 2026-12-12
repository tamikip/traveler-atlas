package com.tamikip.atlas;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

public final class AtlasConfig {
    public enum RegionMode implements TranslatableEnum {
        DEFAULT, RPG_REALMS;
        @Override public Component getTranslatedName() { return Component.translatable("atlas.config.mode." + name().toLowerCase(java.util.Locale.ROOT)); }
    }
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.EnumValue<RegionMode> REGION_MODE = BUILDER
        .comment("DEFAULT: biome names and borders. RPG_REALMS: actual RPG Six Realms surface plates; other worlds/dimensions keep biome mode.")
        .translation("atlas.config.region_mode").defineEnum("regionMode", RegionMode.DEFAULT);
    public static final ModConfigSpec.BooleanValue REGION_ARRIVAL = BUILDER
        .comment("Show a fading title when entering a stable RPG Six Realms plate. Requires RPG_REALMS region mode and a compatible world layout.")
        .translation("atlas.config.region_arrival").define("regionArrival", true);
    public static final ModConfigSpec SPEC = BUILDER.build();
    private static final ModConfigSpec.Builder SERVER_BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue QUICK_TELEPORT = SERVER_BUILDER
        .comment("Allow map teleport without a Warp Stone. Otherwise a carried Waystones Warp Stone is required. Native Waystones costs and cooldowns apply.")
        .translation("atlas.config.quick_teleport").define("quickTeleport", false);
    public static final ModConfigSpec SERVER_SPEC = SERVER_BUILDER.build();
}
