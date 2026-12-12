package com.tamikip.atlas.data;

import java.nio.file.Files;

public final class AtlasTest {
    private static int checks;
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        var directory = Files.createTempDirectory("atlas-test-");
        var atlas = new AtlasData(directory);
        check(atlas.cell(-1, -1) == null, "unexplored terrain stays hidden");
        atlas.put(-1, -1, "minecraft:plains", 0x91A861, 73);
        atlas.put(-256, 0, "minecraft:desert", 0xD6BF82, 62);
        atlas.put(-257, 256, "mod:crystal", 0xAA88CC, -12);
        check(atlas.cell(-4, -4).height() == 73, "negative coordinates use floor division");
        check(atlas.cell(0, 0) == null, "negative and positive cells do not alias");
        check(atlas.cell(-256, 0).biome().equals("minecraft:desert"), "negative tile boundary");
        check(atlas.cell(-257, 256).height() == -12, "negative altitude preserved");
        var first = new AtlasData.Marker("minecraft:village_plains", 20, 70, -40);
        check(atlas.discover(first), "first structure visit recorded");
        check(!atlas.discover(first), "repeated structure visit deduplicated");
        atlas.flush().join();
        var restored = new AtlasData(directory);
        check(restored.cell(-1, -1).height() == 73, "tile round trip");
        check(restored.cell(-257, 256).biome().equals("mod:crystal"), "modded biome persisted");
        check(restored.markers().size() == 1, "marker round trip");
        check(new AtlasData(directory.resolve("other-dimension")).cell(-1, -1) == null, "dimension isolation");
        check(!AtlasData.nearBox(0, 100, 0, -8, 0, -8, 8, 30, 8), "underground structure not revealed from surface");
        check(!AtlasData.nearBox(0, 40, 0, -8, 0, -8, 8, 30, 8), "passing ten blocks above a buried structure does not discover it");
        check(AtlasData.nearBox(12, 65, 0, -8, 60, -8, 8, 80, 8), "nearby structure discovered");
        var viewport = new MapView(100, -80, .5);
        double beforeX = viewport.worldX(610, 800), beforeZ = viewport.worldZ(130, 500);
        viewport.zoom(2, 610, 130, 800, 500);
        check(Math.abs(viewport.worldX(610, 800) - beforeX) < .0001, "cursor anchored zoom X");
        check(Math.abs(viewport.worldZ(130, 500) - beforeZ) < .0001, "cursor anchored zoom Z");
        viewport.zoom(1e9, 400, 250, 800, 500);
        check(viewport.scale == MapView.MAX_SCALE, "maximum zoom clamped");
        viewport.zoom(1e-9, 400, 250, 800, 500);
        check(viewport.scale == MapView.MIN_SCALE, "minimum zoom clamped");
        var terrain = new AtlasData(directory.resolve("render-check"));
        for (int z = -24; z < 280; z += 4) for (int x = -24; x < 540; x += 4) {
            boolean wet = z < 70;
            terrain.put(x, z, wet ? "minecraft:river" : x > 252 ? "minecraft:forest" : "minecraft:plains",
                wet ? 0x408B91 : x > 252 ? 0x7B945B : 0xA0AD69, wet ? 62 : (int) (76 + Math.sin(x / 38.0) * 24 + Math.cos(z / 31.0) * 18));
        }
        int[] left = new Cartography(terrain, terrain.tile(0, 0, false)).render(true);
        int[] right = new Cartography(terrain, terrain.tile(1, 0, false)).render(true);
        int seamDifference = 0;
        for (int z = Cartography.GUTTER; z < AtlasData.SPAN + Cartography.GUTTER; z++)
            for (int x = Cartography.GUTTER - 1; x <= Cartography.GUTTER; x++) {
            int a = left[z * Cartography.PIXELS + AtlasData.SPAN + x], b = right[z * Cartography.PIXELS + x];
            for (int shift : new int[]{0, 8, 16}) seamDifference = Math.max(seamDifference, Math.abs((a >> shift & 255) - (b >> shift & 255)));
        }
        check(seamDifference <= 1, "illustrated terrain and canopy join without tile seams");
        var empty = new AtlasData(directory.resolve("unexplored"));
        int[] hidden = new Cartography(empty, empty.tile(0, 0, true)).render(true);
        check(java.util.Arrays.stream(hidden).allMatch(c -> c == 0), "illustration never paints unexplored cells");
        check(java.util.Arrays.stream(left).distinct().count() > 500, "terrain illustration retains relief and canopy detail");
        var detail = atlas.surfaces();
        detail.put(-1, -1, 0xA28158, SurfaceData.ROOF, 71, 76);
        detail.put(-2, -1, 0xC8B680, SurfaceData.PATH, 70, 70);
        detail.put(-257, 256, 0x688851, SurfaceData.LEAVES, 66, 78);
        var snapshot = detail.snapshot(-4, -4, 8, 8);
        check(snapshot.kind(-1, -1) == SurfaceData.ROOF && snapshot.kind(-2, -1) == SurfaceData.PATH,
            "one-block details are distinct within a legacy four-block cell");
        check(snapshot.top(-1, -1) == 76 && snapshot.ground(-1, -1) == 71, "surface and ground height recorded separately");
        detail.put(-1, -1, 0xAAAAAA, SurfaceData.ROCK, 80, 80);
        check(snapshot.kind(-1, -1) == SurfaceData.ROOF, "background painter uses immutable surface snapshot");
        atlas.flush().join();
        var reloadedDetails = new AtlasData(directory);
        check(reloadedDetails.surfaces().snapshot(-260, 252, 8, 8).kind(-257, 256) == SurfaceData.LEAVES, "detail cache survives reload at negative tile boundaries");
        check(reloadedDetails.markers().size() == 1 && reloadedDetails.cell(-1, -1).height() == 73, "detail sidecar preserves legacy exploration and markers");
        check(RenderLod.forDensity(8).density() >= 8 && RenderLod.forDensity(12).density() >= 12, "close zoom respects physical screen resolution");
        check(RenderLod.forDensity(12).span() * RenderLod.forDensity(12).density() <= 512, "high detail is split into bounded texture tiles");
        check(RenderLod.forDensity(.5).density() == 1, "overview does not waste high resolution textures");
        for (int z = 68; z < 150; z++) for (int x = 216; x < 296; x++)
            terrain.surfaces().put(x, z, x == 255 ? 0xC9B383 : x < 254 ? 0x759554 : 0xA87D4D,
                x == 255 ? SurfaceData.PATH : x < 254 ? SurfaceData.LEAVES : SurfaceData.ROOF, 70, x < 254 ? 80 : 75);
        var detailedLeft = new Cartography(terrain, terrain.tile(0, 0, false));
        int[] fineLeft = detailedLeft.renderPart(224, 80, 32, 8, true);
        int[] fineRight = new Cartography(terrain, terrain.tile(1, 0, false)).renderPart(0, 80, 32, 8, true);
        int fineSize = 32 * 8 + Cartography.GUTTER * 2;
        int fineDifference = 0;
        for (int z = 4; z < fineSize - 4; z++) for (int x = 3; x <= 4; x++) {
            int a = fineLeft[z * fineSize + 256 + x], b = fineRight[z * fineSize + x];
            for (int shift : new int[]{0, 8, 16}) fineDifference = Math.max(fineDifference, Math.abs((a >> shift & 255) - (b >> shift & 255)));
        }
        check(fineDifference <= 1, "eight-times detail remains seamless at negative-independent region borders");
        int[] features = detailedLeft.renderPart(248, 112, 16, 8, false);
        int featureSize = 16 * 8 + 8, row = 8 * featureSize + 4;
        int leaves = features[row + 4 * 8], path = features[row + 7 * 8 + 4], roof = features[row + 10 * 8];
        check(leaves != path && path != roof && leaves != roof, "real one-block path survives between trees and a roof at close zoom");
        int[] emptyFine = new Cartography(empty, empty.tile(0, 0, true)).renderPart(32, 32, 32, 16, true);
        check(java.util.Arrays.stream(emptyFine).allMatch(c -> c == 0), "high resolution does not reveal unexplored terrain");
        var hoverData = new AtlasData(directory.resolve("hover-check"));
        for (int z = -12; z < 44; z += 4) for (int x = -276; x < -212; x += 4)
            hoverData.put(x, z, x == -244 || x == -240 ? "minecraft:river" : "minecraft:plains", x == -244 || x == -240 ? 0x438F99 : 0x98AF71, 70);
        var search = BiomeRegion.search(hoverData, -256, 16);
        check(!search.advance(hoverData, 1), "region search respects per-frame work budget");
        while (!search.advance(hoverData, 32)) {}
        var selected = search.result();
        check(selected.contains(-260, 16) && selected.contains(-248, 16), "hover region crosses negative texture tile boundary");
        check(selected.contains(-236, 16), "same biome across a narrow explored gap joins the hovered region");
        check(!selected.contains(-244, 16) && !selected.contains(-400, 16), "hover excludes another biome and unexplored terrain");
        check(BiomeRegion.search(hoverData, -400, 0) == null, "unexplored cells cannot start a hover region");
        var hoverRaster = new Cartography(hoverData, hoverData.tile(-1, 0, false)).rasterPart(0, 0, 32, 8, true);
        var point = hoverRaster.pick(Cartography.GUTTER + 4 * 8, Cartography.GUTTER + 16 * 8);
        check(point != null && hoverData.cell(point.x(), point.z()).biome().equals("minecraft:plains"), "hover hit uses displayed biome owner");
        int[] mask = hoverRaster.mask(selected);
        int maskSize = 32 * 8 + Cartography.GUTTER * 2;
        check((mask[(Cartography.GUTTER + 16 * 8) * maskSize + Cartography.GUTTER + 4 * 8] >>> 24) > 0,
            "raised overlay preserves selected terrain pixels");
        check((mask[(Cartography.GUTTER + 16 * 8) * maskSize + Cartography.GUTTER + 20 * 8] >>> 24) > 0,
            "raised overlay includes nearby same-biome island");
        check(mask[(Cartography.GUTTER + 16 * 8) * maskSize + Cartography.GUTTER + 16 * 8] == 0,
            "gap terrain remains transparent in raised overlay");
        var gaps = new AtlasData(directory.resolve("region-gaps"));
        for (int z = -36; z <= 36; z += 4) for (int x = -36; x <= 100; x += 4)
            gaps.put(x, z, "minecraft:plains", 0x98AF71, 70);
        for (int z = 0; z < 12; z += 4) for (int x = 0; x < 12; x += 4) {
            gaps.put(x, z, "minecraft:cherry_grove", 0xC4A1AB, 70);
            gaps.put(x + 36, z, "minecraft:cherry_grove", 0xC4A1AB, 70);
            gaps.put(x + 80, z, "minecraft:cherry_grove", 0xC4A1AB, 70);
        }
        gaps.put(-4, -4, "minecraft:cherry_grove", 0xC4A1AB, 70);
        gaps.put(-16, -16, "minecraft:cherry_grove", 0xC4A1AB, 70);
        var gapSearch = BiomeRegion.search(gaps, 4, 4);
        while (!gapSearch.advance(gaps, 64)) {}
        var group = gapSearch.result();
        check(group.contains(40, 4), "twenty-four-block gap is included");
        check(group.contains(-4, -4) && group.contains(-16, -16), "diagonal nearby patches join symmetrically");
        check(!group.contains(84, 4), "distant same-biome patch stays independent");
        check(!group.contains(24, 4), "intervening biome is not absorbed into the group");
        var reverseSearch = BiomeRegion.search(gaps, 40, 4);
        while (!reverseSearch.advance(gaps, 64)) {}
        check(reverseSearch.result().contains(4, 4) && reverseSearch.result().contains(-16, -16), "group membership is independent of hovered island");
        var fogGap = new AtlasData(directory.resolve("fog-gap"));
        fogGap.put(0, 0, "minecraft:forest", 0x759554, 70);
        fogGap.put(12, 0, "minecraft:forest", 0x759554, 70);
        var fogSearch = BiomeRegion.search(fogGap, 0, 0);
        while (!fogSearch.advance(fogGap, 64)) {}
        check(!fogSearch.result().contains(12, 0), "unknown fog cannot bridge a region");
        var end = new AtlasData(directory.resolve("end-void"));
        for (int z = -24; z < 280; z += 4) for (int x = -24; x < 280; x += 4)
            end.put(x, z, "minecraft:the_end", x < 128 ? 0xE5DFA6 : 0, x < 128 ? 64 : -1);
        var endRaster = new Cartography(end, end.tile(0, 0, false)).rasterPart(96, 96, 64, 2, true);
        check(endRaster.pick(4 + 48 * 2, 4 + 24 * 2) == null, "explored void is not selectable land");
        check(BiomeRegion.search(end, 144, 120) == null, "void cannot start a biome hover region");
        check(end.tile(0, 0, false).labels().stream().allMatch(label -> label.x() < 128), "biome labels stay on the island");
        endChecks(directory);
        nativeColorChecks(directory);
        foliageChecks(directory);
        waypointChecks(directory);
        fogChecks(directory);
        netherChecks(directory);
        sourceChecks(directory);
        cavernChecks();
        atlas.close(); restored.close();
        System.out.println("ATLAS_TEST_PASS checks=" + checks);
    }
    private static void sourceChecks(java.nio.file.Path root) throws Exception {
        var dir = root.resolve("material-sources");
        var source = new SurfaceData.Source("{Name:\"example:crystal\",Properties:{axis:\"x\"}}", "example:violet", false);
        var data = new AtlasData(dir);
        data.surfaces().put(-2, 258, 0x442288, SurfaceData.ROCK | SurfaceData.SAMPLED, -20, 45, source);
        data.surfaces().put(-1, 258, 0x654321, SurfaceData.ROCK, -20, 45);
        data.close(); data = new AtlasData(dir);
        var snap = data.surfaces().snapshot(-4, 256, 8, 8);
        check(source.equals(snap.source(-2, 258)), "material state properties and biome survive negative-region reload");
        check(snap.source(-1, 258) == null, "unattributed legacy samples do not acquire invented material identity");
        int[] changed = {0};
        data.surfaces().recolor((saved, x, y, z, old) -> 0x2288AA, (x, z, packed) -> changed[0]++, Long.MAX_VALUE, 17);
        check(changed[0] == 0, "recolor respects work limit before reaching a distant sample");
        data.surfaces().recolor((saved, x, y, z, old) -> 0x2288AA, (x, z, packed) -> changed[0]++, Long.MAX_VALUE, 65536);
        snap = data.surfaces().snapshot(-4, 256, 8, 8);
        check((snap.packed(-2, 258) & 0xFFFFFF) == 0x2288AA && snap.top(-2, 258) == 45 && snap.ground(-2, 258) == -20,
            "stored sources recolor without changing geometry or requiring world chunks");
        check((snap.packed(-1, 258) & 0xFFFFFF) == 0x654321 && snap.packed(0, 258) == 0, "recolor preserves legacy pixels and unexplored columns");
        data.surfaces().invalidateColors();
        data.surfaces().recolor((saved, x, y, z, old) -> 0x886622, (x, z, packed) -> {}, Long.MAX_VALUE, 65536);
        data.close(); data = new AtlasData(dir);
        check((data.surfaces().snapshot(-4, 256, 8, 8).packed(-2, 258) & 0xFFFFFF) == 0x886622, "resource invalidation recolors and persists again");
        data.close();
        var legacy = root.resolve("old-surface-format/surface/0_0.surface");
        AtlasData.atomicWrite(legacy, out -> {
            out.writeInt(0x41545331);
            for (int i = 0; i < 65536; i++) { out.writeInt(i == 0 ? SurfaceData.ROCK << 24 | 0x832D2D : 0); out.writeShort(60); out.writeShort(60); }
        });
        data = new AtlasData(legacy.getParent().getParent());
        snap = data.surfaces().snapshot(0, 0, 2, 2);
        check(snap.kind(0, 0) == SurfaceData.ROCK && snap.source(0, 0) == null, "ATS1 surface files remain readable without fabricating sources");
        byte[] original = Files.readAllBytes(legacy);
        data.surfaces().put(0, 0, 0x832D2D, SurfaceData.ROCK, 60, 60, source);
        data.close();
        check(java.util.Arrays.equals(original, Files.readAllBytes(legacy.resolveSibling("0_0.surface.v1-backup"))), "first material-format upgrade preserves the complete previous surface file");
        data = new AtlasData(legacy.getParent().getParent());
        check(source.equals(data.surfaces().snapshot(0, 0, 2, 2).source(0, 0)), "upgraded legacy surface reloads its newly recorded material");
        data.close();
    }
    private static void cavernChecks() {
        check(CavernSurface.find(-64, 319, y -> y >= 300 || y <= 180) == 180, "ceiling terrain above Y=110 is sampled from dimension bounds");
        check(CavernSurface.find(-64, 447, y -> y >= 300 && y <= 303 || y <= 180) == 180, "air above a roof is skipped before selecting the cavern floor");
        check(CavernSurface.find(-64, 319, y -> y >= 300 || y <= 180 && y != 179) == 180, "panorama keeps the upper exposed platform rather than a lower floor");
        check(CavernSurface.find(-64, 127, y -> y >= 115 && y != 122 || y <= 40) == 40, "one-block pockets inside a roof do not become cavern terrain");
        check(CavernSurface.find(-64, 319, y -> y <= -12) == -12, "ceiling-tagged dimension without a roof still maps its terrain");
        check(CavernSurface.find(-64, 319, y -> false) == -65, "empty cavern columns are explicit void");
        check(CavernSurface.find(-64, 319, y -> true) == -65, "solid roof columns are not painted as traversable terrain");
    }
    private static void endChecks(java.nio.file.Path root) {
        var legacy = new AtlasData(root.resolve("legacy-end"));
        for (int z = -24; z < 280; z += 4) for (int x = -24; x < 280; x += 4)
            legacy.put(x, z, "minecraft:the_end", 0xC2BD91, x < 128 ? 56 : -1);
        for (int z = -24; z < 280; z++) for (int x = -24; x < 280; x++)
            legacy.surfaces().put(x, z, x < 128 ? 0xF7E9A3 : 0, SurfaceData.GROUND, x < 128 ? 56 : -1, x < 128 ? 56 : -1);
        legacy.put(2, 2, "minecraft:the_end", 0xC2BD91, 0);
        legacy.surfaces().put(2, 2, 0xF7E9A3, SurfaceData.GROUND, 0, 0);
        legacy.surfaces().put(10, 10, 0x191919, SurfaceData.GROUND, 90, 90);
        legacy.surfaces().put(11, 10, 0x707070, SurfaceData.GROUND, 65, 65);
        legacy.surfaces().put(12, 10, 0x191919, SurfaceData.ROOF, 65, 65);
        legacy.discover(new AtlasData.Marker("minecraft:end_city", 12, 70, 12)); legacy.close();
        var repaired = new AtlasData(root.resolve("legacy-end"), "minecraft:the_end", 0);
        var surface = repaired.surfaces().snapshot(0, 0, 256, 256);
        check(repaired.cell(144, 120).isVoid() && surface.kind(144, 120) == SurfaceData.VOID,
            "legacy explored air columns upgrade without re-exploring");
        check(!repaired.cell(2, 2).isVoid() && surface.kind(2, 2) == SurfaceData.END_STONE,
            "solid blocks at minimum build height remain land");
        check(surface.kind(10, 10) == SurfaceData.OBSIDIAN && surface.kind(11, 10) == SurfaceData.STONEWORK,
            "legacy End materials recover from their recorded map colors");
        check(surface.kind(12, 10) == SurfaceData.ROOF && repaired.cell(900, 900) == null,
            "migration preserves classified builds and unknown terrain");
        var raster = new Cartography(repaired, repaired.tile(0, 0, false)).rasterPart(96, 96, 64, 4, true);
        int size = raster.size(), voidAt = (4 + 24 * 4) * size + 4 + 48 * 4;
        check(raster.colors()[voidAt] == (0xFF000000 | Cartography.VOID_COLOR), "explored void is opaque dark purple");
        check(raster.pick(4 + 48 * 4, 4 + 24 * 4) == null, "legacy void has no hover owner");
        int shore = raster.colors()[(4 + 24 * 4) * size + 4 + 30 * 4];
        int inland = raster.colors()[(4 + 24 * 4) * size + 4 + 24 * 4];
        check(colorDifference(shore, inland) < 5, "flat island edge does not invent a slope toward the void floor");
        for (int z = 108; z < 114; z++) for (int x = 104; x < 110; x++) {
            repaired.surfaces().put(x, z, 0x191919, SurfaceData.OBSIDIAN, 100, 100);
            repaired.put(x, z, "minecraft:the_end", 0xE5DFA6, 100);
        }
        var withPillar = new Cartography(repaired, repaired.tile(0, 0, false)).rasterPart(96, 96, 64, 4, true);
        int pillar = withPillar.colors()[(4 + 15 * 4) * size + 4 + 11 * 4];
        check((pillar >> 16 & 255) < 70 && (pillar >> 8 & 255) < 70, "obsidian pillar stays dark instead of inheriting biome yellow");
        int adjacent = (4 + 15 * 4) * size + 4 + 16 * 4;
        check(colorDifference(withPillar.colors()[adjacent], raster.colors()[adjacent]) <= 1,
            "pillar height does not create circular hills in adjacent end stone");
        var selected = BiomeRegion.search(repaired, 120, 120);
        while (!selected.advance(repaired, 1024)) {}
        int[] mask = withPillar.mask(selected.result());
        check(mask[voidAt] == 0 && mask[adjacent] != 0, "raised island mask preserves terrain and excludes explored void");
        var islands = new AtlasData(root.resolve("end-islands"));
        for (int x = 0; x <= 64; x += 4)
            islands.put(x, 0, "minecraft:the_end", x == 0 || x == 20 || x == 60 ? 0xE5DFA6 : 0, 56);
        var islandSearch = BiomeRegion.search(islands, 0, 0);
        while (!islandSearch.advance(islands, 64)) {}
        check(islandSearch.result().contains(20, 0) && !islandSearch.result().contains(60, 0),
            "short explored void gaps join nearby island fragments without joining distant islands");
        check(!islandSearch.result().contains(8, 0), "bridged void remains outside the raised group");
        repaired.close();
        var persisted = new AtlasData(root.resolve("legacy-end"), "minecraft:the_end", 0);
        check(persisted.cell(144, 120).isVoid() && persisted.markers().size() == 1
            && persisted.surfaces().snapshot(144, 120, 1, 1).kind(144, 120) == SurfaceData.VOID,
            "upgraded caches persist with existing structure discoveries");
        var overworld = new AtlasData(root.resolve("negative-overworld"));
        overworld.put(2, 2, "minecraft:plains", 0x98AF71, -1);
        overworld.surfaces().put(2, 2, 0, SurfaceData.GROUND, -1, -1); overworld.close();
        var belowSea = new AtlasData(root.resolve("negative-overworld"), "minecraft:overworld", -64);
        check(!belowSea.cell(2, 2).isVoid() && belowSea.surfaces().snapshot(2, 2, 1, 1).kind(2, 2) == SurfaceData.GROUND,
            "negative overworld altitudes are not mistaken for End void");
    }
    private static int colorDifference(int a, int b) {
        int result = 0;
        for (int shift : new int[]{0, 8, 16}) result = Math.max(result, Math.abs((a >> shift & 255) - (b >> shift & 255)));
        return result;
    }
    private static void netherChecks(java.nio.file.Path root) {
        var legacy = new AtlasData(root.resolve("legacy-nether"));
        for (int z = -40; z < 296; z += 4) for (int x = -40; x < 296; x += 4)
            legacy.put(x, z, x < 128 ? "minecraft:crimson_forest" : "minecraft:warped_forest", 0x76955F, 70);
        for (int z = 48; z < 88; z++) for (int x = 48; x < 208; x++)
            legacy.surfaces().put(x, z, x < 128 ? 0x832D2D : 0x257E79, x < 128 ? SurfaceData.ROCK : SurfaceData.LEAVES, 70, 70);
        legacy.put(2, 2, "minecraft:nether_wastes", 0xCD8051, 31);
        legacy.put(6, 2, "minecraft:crimson_forest", Cartography.SAMPLED_FLAG | 0xB03068, 70);
        legacy.discover(new AtlasData.Marker("minecraft:fortress", 48, 70, 48)); legacy.close();
        var repaired = new AtlasData(root.resolve("legacy-nether"), "minecraft:the_nether", 0);
        int crimson = repaired.cell(64, 64).color(), warped = repaired.cell(192, 64).color();
        check((crimson >> 16 & 255) > (crimson >> 8 & 255) + 30 && (warped >> 8 & 255) > (warped >> 16 & 255) + 30,
            "legacy crimson and warped forest palettes no longer match green overworld forest");
        check((crimson & Cartography.SAMPLED_FLAG) != 0 && (warped & Cartography.SAMPLED_FLAG) != 0,
            "legacy Nether colors opt into source-preserving shading");
        check((repaired.cell(2, 2).color() & 0xFFFFFF) == 0xCD8051 && repaired.cell(6, 2).color() == (Cartography.SAMPLED_FLAG | 0xB03068),
            "palette migration preserves recorded lava and existing resource-pack source colors");
        var drawing = new Cartography(repaired, repaired.tile(0, 0, false)).rasterPart(48, 48, 160, 1, false);
        int red = drawing.colors()[(4 + 16) * drawing.size() + 4 + 16], cyan = drawing.colors()[(4 + 16) * drawing.size() + 4 + 144];
        check((red >> 16 & 255) > 2 * (red >> 8 & 255), "cached red Nether rock is not painted olive green");
        check((cyan >> 8 & 255) > 2 * (cyan >> 16 & 255) && (cyan & 255) > 2 * (cyan >> 16 & 255), "cached warped canopy keeps its cyan hue");
        repaired.close();
        var restored = new AtlasData(root.resolve("legacy-nether"), "minecraft:the_nether", 0);
        check(restored.cell(64, 64).color() == crimson && restored.markers().size() == 1 && restored.cell(500, 500) == null,
            "Nether migration persists while preserving landmarks and unexplored areas");
        restored.close();
    }
    private static void fogChecks(java.nio.file.Path directory) {
        check(FogPaint.color(-123.5, 82.25) == FogPaint.color(-123.5 + FogPaint.PERIOD, 82.25 - FogPaint.PERIOD), "cloud field repeats seamlessly across negative coordinates");
        int low = 255, high = 0;
        for (int z = 0; z < FogPaint.PERIOD; z += 23) for (int x = 0; x < FogPaint.PERIOD; x += 23) {
            int green = FogPaint.color(x, z) >> 8 & 255;
            low = Math.min(low, green); high = Math.max(high, green);
        }
        check(high - low > 45, "unexplored fog has distinct dark pools and pale clouds");
        check(FogPaint.reveal(0, 10, -20) == 0 && FogPaint.reveal(32, 10, -20) == 1, "fog preserves hidden exterior and fully revealed interior");
        double previous = 0;
        for (int i = 0; i <= 64; i++) {
            double reveal = FogPaint.reveal(i / 2.0, 10, -20);
            if (reveal < previous || reveal > 1) throw new AssertionError("Fog reveal must be monotonic");
            previous = reveal;
        }
        check(true, "advancing exploration smoothly clears the cloud bank");
        boolean[] known = new boolean[12 * 12]; java.util.Arrays.fill(known, true);
        for (int z = 0; z < 12; z++) known[z * 12] = false;
        double[] distance = FogPaint.distances(known, 12, 4, 32);
        check(distance[6 * 12] == 0 && distance[6 * 12 + 1] == 4 && distance[6 * 12 + 10] == 32, "fog distance is bounded and follows exploration rather than biome borders");
        var edge = new AtlasData(directory.resolve("fog-seam"));
        for (int z = -40; z < 160; z += 4) for (int x = -40; x < 556; x += 4) edge.put(x, z, "minecraft:plains", 0x91A861, 73);
        int[] a = new Cartography(edge, edge.tile(0, 0, false)).render(false);
        int[] b = new Cartography(edge, edge.tile(1, 0, false)).render(false);
        int difference = 0;
        for (int z = 132; z < 164; z++) for (int shift : new int[]{0,8,16,24}) {
            int ca = a[(z + Cartography.GUTTER) * Cartography.PIXELS + 256 + Cartography.GUTTER];
            int cb = b[(z + Cartography.GUTTER) * Cartography.PIXELS + Cartography.GUTTER];
            difference = Math.max(difference, Math.abs((ca >> shift & 255) - (cb >> shift & 255)));
        }
        check(difference <= 1, "cloud transition color and alpha join across map tiles");
        check(a[(164 + Cartography.GUTTER) * Cartography.PIXELS + 128] == 0, "cloud styling does not invent unknown terrain pixels");
    }
    private static void waypointChecks(java.nio.file.Path root) {
        var file = root.resolve("waypoints.bin");
        var points = new WaypointData(file);
        var home = points.put(0, "家 · Home", -123, 456);
        var loaded = new WaypointData(file);
        check(loaded.points().size() == 1 && loaded.points().getFirst().equals(home), "named waypoint persists with Unicode and negative coordinates");
        loaded.put(home.id(), "新家", 88, -99);
        check(new WaypointData(file).points().getFirst().name().equals("新家") && loaded.points().size() == 1, "editing a waypoint preserves its identity");
        check(new WaypointData(root.resolve("other-dimension/waypoints.bin")).points().isEmpty(), "waypoints remain isolated by world and dimension path");
        loaded.remove(home.id());
        check(new WaypointData(file).points().isEmpty(), "removed waypoint stays removed after reload");
    }
    private static void foliageChecks(java.nio.file.Path root) {
        var atlas = new AtlasData(root.resolve("foliage-lighting"));
        for (int z = -24; z < 280; z += 4) for (int x = -24; x < 280; x += 4)
            atlas.put(x, z, "unknown:forest", 0x4F4893, 70);
        for (int z = 40; z < 160; z++) for (int x = 40; x < 160; x++)
            atlas.surfaces().put(x, z, 0x4479A8, SurfaceData.LEAVES | SurfaceData.SAMPLED, 70, 80 + x % 3);
        var raster = new Cartography(atlas, atlas.tile(0, 0, false)).rasterPart(80, 80, 32, 4, false);
        int lo = 255, hi = 0;
        for (int z = 24; z < 100; z++) for (int x = 24; x < 100; x++) {
            int color = raster.colors()[z * raster.size() + x];
            int light = ((color >> 16 & 255) * 3 + (color >> 8 & 255) * 6 + (color & 255)) / 10;
            lo = Math.min(lo, light); hi = Math.max(hi, light);
        }
        check(hi - lo < 10, "small leaf height steps do not produce repeated bright ridges");
        for (int z = 40; z < 160; z++) for (int x = 40; x < 160; x++)
            atlas.surfaces().put(x, z, 0x28334F, SurfaceData.LEAVES | SurfaceData.SAMPLED, 70, 80);
        raster = new Cartography(atlas, atlas.tile(0, 0, false)).rasterPart(80, 80, 32, 4, false);
        int color = raster.colors()[68 * raster.size() + 68];
        check((color >> 16 & 255) <= 43 && (color & 255) - (color >> 16 & 255) >= 35,
            "dark foliage keeps its hue and does not acquire a pale gray wash");
        for (int z = 40; z < 160; z += 4) for (int x = -48; x < 64; x += 4)
            atlas.put(x, z, "unknown:forest", 0x4F4893, 70);
        for (int z = 40; z < 160; z++) for (int x = -48; x < 64; x++)
            atlas.surfaces().put(x, z, 0x4479A8, SurfaceData.LEAVES | SurfaceData.SAMPLED, 70,
                80 + (int) (4 * Math.sin(x / 6.0) * Math.cos(z / 7.0)));
        var left = new Cartography(atlas, atlas.tile(-1, 0, false)).rasterPart(224, 80, 32, 4, false);
        var right = new Cartography(atlas, atlas.tile(0, 0, false)).rasterPart(0, 80, 32, 4, false);
        int difference = 0, low = 255, high = 0;
        for (int z = 8; z < 128; z++) {
            for (int x = 3; x <= 4; x++) difference = Math.max(difference,
                colorDifference(left.colors()[z * left.size() + 128 + x], right.colors()[z * right.size() + x]));
            int light = right.colors()[z * right.size() + 64] & 255;
            low = Math.min(low, light); high = Math.max(high, light);
        }
        check(difference <= 1, "smoothed colored crowns remain seamless across negative tile coordinates");
        check(high - low > 12, "broad real canopy relief remains visible after removing block-scale ridges");
    }
    private static void nativeColorChecks(java.nio.file.Path root) {
        var atlas = new AtlasData(root.resolve("unknown-dimension-colors"));
        for (int z = -24; z < 280; z += 4) for (int x = -24; x < 280; x += 4)
            atlas.put(x, z, "unseen_mod:azure_forest", 0x4F4893, 70);
        for (int z = 60; z < 150; z++) for (int x = 60; x < 150; x++)
            atlas.surfaces().put(x, z, 0x6699D8, SurfaceData.LEAVES, 70, 80);
        var raster = new Cartography(atlas, atlas.tile(0, 0, false)).rasterPart(80, 80, 32, 4, false);
        int leaf = raster.colors()[68 * raster.size() + 68];
        check((leaf & 255) > (leaf >> 8 & 255) + 15, "unknown blue-leaved forest retains blue instead of the default green");
        for (int z = 60; z < 150; z++) for (int x = 60; x < 150; x++)
            atlas.surfaces().put(x, z, x >= 94 && x < 99 ? 0x171629 : 0x6E4488, SurfaceData.GROUND, 70, 70);
        raster = new Cartography(atlas, atlas.tile(0, 0, false)).rasterPart(80, 80, 32, 4, false);
        int ground = raster.colors()[68 * raster.size() + 44], wall = raster.colors()[68 * raster.size() + 68];
        check(colorDifference(ground, wall) > 45, "unregistered mod building material stays visible against its biome ground");
        for (int z = 60; z < 150; z++) for (int x = 60; x < 150; x++)
            atlas.surfaces().put(x, z, 0x483354, SurfaceData.WATER, 64, 70);
        raster = new Cartography(atlas, atlas.tile(0, 0, false)).rasterPart(80, 80, 32, 4, false);
        int water = raster.colors()[68 * raster.size() + 68];
        check((water >> 16 & 255) > (water >> 8 & 255), "unknown purple fluid is not repainted turquoise");
        atlas.surfaces().put(-2, -2, 0x6699D8, SurfaceData.LEAVES | SurfaceData.SAMPLED, 70, 80);
        atlas.close();
        var stored = new AtlasData(root.resolve("unknown-dimension-colors")).surfaces().snapshot(-2, -2, 1, 1);
        check(stored.kind(-2, -2) == SurfaceData.LEAVES && SurfaceData.sampled(stored.packed(-2, -2)),
            "sampled-color metadata preserves material identity and survives cache reload");
        check(Cartography.isWater(Cartography.WATER_FLAG | 0xA44A83), "fluid classification supports arbitrary colors without a palette whitelist");
        var mixed = new AtlasData(root.resolve("mod-block-vanilla-biome"));
        for (int z = -24; z < 280; z += 4) for (int x = -24; x < 280; x += 4)
            mixed.put(x, z, "minecraft:plains", 0x98AF71, 70);
        for (int z = 60; z < 150; z++) for (int x = 60; x < 150; x++)
            mixed.surfaces().put(x, z, 0x493B97, SurfaceData.LEAVES | SurfaceData.SAMPLED, 70, 80);
        raster = new Cartography(mixed, mixed.tile(0, 0, false)).rasterPart(80, 80, 32, 4, false);
        int purple = raster.colors()[68 * raster.size() + 68];
        check((purple & 255) > (purple >> 8 & 255) + 30, "custom blocks retain their hue even inside a vanilla biome");
        var old = new AtlasData(root.resolve("biome-palette-upgrade"));
        old.put(2, 2, "new_mod:forest", 0x76955F, 71);
        old.discover(new AtlasData.Marker("new_mod:tower", 2, 71, 2)); old.close();
        var migrated = new AtlasData(root.resolve("biome-palette-upgrade"), "new_mod:world", -64,
            cell -> new AtlasData.Cell(cell.biome(), 0x4F4893 | Cartography.SAMPLED_FLAG, cell.height()));
        check((migrated.cell(2, 2).color() & 0xFFFFFF) == 0x4F4893 && migrated.markers().size() == 1,
            "registry-driven legacy palette migration retains discoveries and heights");
        migrated.close();
        check((new AtlasData(root.resolve("biome-palette-upgrade")).cell(2, 2).color() & 0xFFFFFF) == 0x4F4893,
            "corrected legacy biome color persists without deleting exploration");
    }
}
