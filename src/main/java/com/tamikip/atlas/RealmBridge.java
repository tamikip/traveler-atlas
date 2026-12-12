package com.tamikip.atlas;

import com.mojang.serialization.JsonOps;
import com.tamikip.atlas.data.RegionOverlay;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.neoforged.fml.ModList;

public final class RealmBridge {
    private static final String TERRAIN = "com.tamikip.rpgworld.gen.RealmTerrain";
    public record Layout(long seed, int version, String modVersion) {}
    private static String modVersion() {
        return ModList.get().getModContainerById("rpgworld").map(m -> m.getModInfo().getVersion().toString()).orElse("");
    }
    public static Layout describe(ServerLevel level) {
        if (!level.getChunkSource().getGenerator().getClass().getName().equals("com.tamikip.rpgworld.RealmGenerator")) return null;
        try {
            var density = level.getChunkSource().randomState().sampler().temperature();
            var json = DensityFunction.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()), density)
                .getOrThrow().getAsJsonObject();
            int version = json.has("layout_version") ? json.get("layout_version").getAsInt() : 4;
            var terrain = density.getClass().getField("terrain").get(density);
            return new Layout(terrain.getClass().getField("seed").getLong(terrain), version, modVersion());
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.getLogger("TravelerAtlas").log(System.Logger.Level.WARNING, "RPG layout could not be read; using biome mode", e);
            return null;
        }
    }
    public static RegionOverlay create(Layout layout) {
        if (layout == null || layout.version < 4 || layout.version > 5 || !layout.modVersion.equals(modVersion())) return null;
        try {
            var type = Class.forName(TERRAIN);
            var terrain = type.getConstructor(long.class, int.class).newInstance(layout.seed, layout.version);
            var sample = type.getMethod("sample", int.class, int.class);
            var result = sample.getReturnType();
            var realm = result.getMethod("realm"); var gx = result.getMethod("gridX"); var gz = result.getMethod("gridZ");
            var id = realm.getReturnType().getMethod("id");
            return new RegionOverlay((x, z) -> {
                try {
                    var point = sample.invoke(terrain, x, z);
                    return "rpgworld:" + id.invoke(realm.invoke(point)) + "/" + gx.invoke(point) + "/" + gz.invoke(point);
                } catch (ReflectiveOperationException e) { throw new IllegalStateException("RPG plate sampling failed", e); }
            });
        } catch (ReflectiveOperationException | LinkageError e) {
            System.getLogger("TravelerAtlas").log(System.Logger.Level.WARNING, "RPG layout integration unavailable; using biome mode", e);
            return null;
        }
    }
}
