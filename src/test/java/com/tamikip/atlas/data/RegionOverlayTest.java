package com.tamikip.atlas.data;

import java.nio.file.Files;
import java.util.Arrays;

public final class RegionOverlayTest {
    private static int checks;
    private static void check(boolean pass, String name) {
        checks++;
        if (!pass) throw new AssertionError(name);
    }
    public static void main(String[] args) throws Exception {
        var root = Files.createTempDirectory("atlas-plates-");
        var data = new AtlasData(root);
        for (int z = -40; z < 296; z += 4) for (int x = -40; x < 296; x += 4)
            data.put(x, z, x < 128 ? "minecraft:forest" : "minecraft:river", 0x779655, 75);
        var tile = data.tile(0, 0, false);
        int[] baseline = new Cartography(data, tile).render(false);
        var united = new RegionOverlay((x, z) -> "rpgworld:forest/0/0");
        data.regions(united);
        check(data.labels(tile).size() == 1, "one plate unites different biomes into one label");
        check(data.labels(tile).getFirst().biome().equals("rpgworld:forest/0/0"), "labels use plate identity");
        check(Arrays.equals(baseline, new Cartography(data, tile).render(true)), "internal biome borders disappear without changing terrain colors");
        var split = new RegionOverlay((x, z) -> "rpgworld:forest/" + (x < 100 ? "-1" : "0") + "/0");
        data.regions(split);
        check(data.labels(tile).size() == 2, "same-name plates remain distinct");
        check(!Arrays.equals(baseline, new Cartography(data, tile).render(true)), "real plate border is rendered");
        var plate = BiomeRegion.plate("rpgworld:forest/-1/0", split);
        check(plate.contains(-5, -9) && !plate.contains(140, 0), "plate hover follows identity including negative coordinates");
        check(data.regionId(4000, 4000) == null, "unknown terrain has no visible region identity");
        check(data.cell(180, 100).biome().equals("minecraft:river"), "raw biome metadata retained");
        data.regions(null);
        check(data.labels(tile).size() == 2, "switching back restores biome labels");
        check(Arrays.equals(baseline, new Cartography(data, tile).render(false)), "default render unchanged after mode switch");
        data.flush().join();
        try (var loaded = new AtlasData(root)) {
            check(loaded.cell(180, 100).biome().equals("minecraft:river"), "mode does not rewrite persisted biome data");
        }
        var empty = new AtlasData(root.resolve("empty")); empty.regions(united);
        check(Arrays.stream(new Cartography(empty, empty.tile(0, 0, true)).render(true)).allMatch(c -> c == 0), "plate layout never reveals fogged terrain");
        String[] a = new String[84 * 84];
        for (int i = 0; i < a.length; i++) a[i] = i % 84 + i / 84 < 84 ? "a" : "b";
        String[] b = a.clone(); b[0] = "b";
        var fieldA = new RegionOverlay.Field(a, 84, 10); var fieldB = new RegionOverlay.Field(b, 84, 10);
        boolean stable = true;
        for (double z = 120; z < 140; z += .25) for (double x = 120; x < 140; x += .25)
            stable &= fieldA.id(fieldA.owner(x, z)).equals(fieldB.id(fieldB.owner(x, z)));
        check(stable, "boundary ties are independent of tile palette order");
        data.close(); empty.close();
        System.out.println("Region overlay checks passed: " + checks);
    }
}
