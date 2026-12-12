package com.tamikip.atlas.data;

/** World-space illustration: neighboring atlas tiles evaluate the same terrain at their seams. */
public final class Cartography {
    public static final int GUTTER = 4, PIXELS = AtlasData.SPAN + GUTTER * 2;
    private static final int PAD = 10, GRID = AtlasData.SIZE + PAD * 2;
    private record Sample(String biome, int color, double height, double dx, double dz, double water, double reveal, boolean forest, boolean cold, boolean empty, int owner) {}
    public static final int VOID_COLOR = 0x171226;
    public static final int WATER_FLAG = 0x01000000, SAMPLED_FLAG = 0x02000000;
    public record Point(int x, int z) {}
    public record Raster(int[] colors, short[] owners, int size, int originX, int originZ) {
        public Point pick(int x, int z) {
            if (x < 0 || z < 0 || x >= size || z >= size) return null;
            int at = z * size + x, owner = owners[at] - 1;
            if (owner < 0 || colors[at] >>> 24 < 96) return null;
            return new Point(originX + (owner % GRID - PAD) * AtlasData.CELL,
                originZ + (owner / GRID - PAD) * AtlasData.CELL);
        }
        public int[] mask(BiomeRegion region) {
            boolean[] selected = new boolean[GRID * GRID + 1];
            for (int i = 0; i < GRID * GRID; i++) selected[i + 1] = region.contains(
                originX + (i % GRID - PAD) * AtlasData.CELL, originZ + (i / GRID - PAD) * AtlasData.CELL);
            int[] result = new int[colors.length]; boolean found = false;
            for (int i = 0; i < result.length; i++) if (selected[owners[i]]) {
                result[i] = colors[i]; found |= (result[i] >>> 24) != 0;
            }
            return found ? result : new int[0];
        }
    }
    private final AtlasData.Cell[] cells = new AtlasData.Cell[GRID * GRID];
    private final double[] elevations = new double[GRID * GRID];
    private final double[] explored;
    private final double[] wetness = new double[GRID * GRID];
    private final int[] biomeKeys = new int[GRID * GRID];
    private final String[] biomeNames;
    private final int[] biomeColors;
    private final double[][] regions;
    private final int originX, originZ;
    private final SurfaceData.Snapshot surfaces;
    private final RegionOverlay.Field plates;
    private static final int DETAIL_GRID = AtlasData.SPAN + 48;
    private final double[] crowns = new double[DETAIL_GRID * DETAIL_GRID];
    private final double[] foliageHeights = new double[DETAIL_GRID * DETAIL_GRID];

    public Cartography(AtlasData data, AtlasData.Tile tile) {
        originX = tile.x * AtlasData.SPAN; originZ = tile.z * AtlasData.SPAN;
        surfaces = data.surfaces().snapshot(originX - 24, originZ - 24, AtlasData.SPAN + 48, AtlasData.SPAN + 48);
        double[] horizontal = new double[crowns.length];
        int[] kernel = {1, 4, 6, 4, 1};
        for (int z = 0; z < DETAIL_GRID; z++) for (int x = 2; x < DETAIL_GRID - 2; x++)
            for (int dx = -2; dx <= 2; dx++)
                if (surfaces.kind(originX - 24 + x + dx, originZ - 24 + z) == SurfaceData.LEAVES)
                    horizontal[z * DETAIL_GRID + x] += kernel[dx + 2] / 16.0;
        for (int z = 2; z < DETAIL_GRID - 2; z++) for (int x = 2; x < DETAIL_GRID - 2; x++)
            for (int dz = -2; dz <= 2; dz++) crowns[z * DETAIL_GRID + x] += horizontal[(z + dz) * DETAIL_GRID + x] * kernel[dz + 2] / 16.0;
        smoothFoliage();
        for (int z = 0; z < GRID; z++) for (int x = 0; x < GRID; x++)
            cells[z * GRID + x] = data.cell(originX + (x - PAD) * AtlasData.CELL, originZ + (z - PAD) * AtlasData.CELL);
        if (data.regions() == null) plates = null;
        else {
            String[] ids = new String[cells.length];
            for (int i = 0; i < cells.length; i++) if (cells[i] != null && !cells[i].isVoid())
                ids[i] = data.regions().id(originX + (i % GRID - PAD) * AtlasData.CELL, originZ + (i / GRID - PAD) * AtlasData.CELL);
            plates = new RegionOverlay.Field(ids, GRID, PAD);
        }
        boolean[] known = new boolean[cells.length];
        for (int i = 0; i < cells.length; i++) known[i] = cells[i] != null;
        explored = FogPaint.distances(known, GRID, AtlasData.CELL, 32);
        var palette = new java.util.LinkedHashMap<String, Integer>();
        java.util.Arrays.fill(biomeKeys, -1);
        for (int i = 0; i < cells.length; i++) if (cells[i] != null)
            biomeKeys[i] = palette.computeIfAbsent(cells[i].biome(), ignored -> palette.size());
        biomeNames = palette.keySet().toArray(String[]::new); biomeColors = new int[palette.size()];
        regions = new double[palette.size()][cells.length];
        for (int i = 0; i < cells.length; i++) if (cells[i] != null && !cells[i].isVoid()) {
            int key = biomeKeys[i];
            if (biomeColors[key] == 0 || !isWater(cells[i].color())) biomeColors[key] = cells[i].color();
        }
        for (int z = 0; z < GRID; z++) for (int x = 0; x < GRID; x++) {
            int index = z * GRID + x;
            double regionWeight = 0;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int sx = x + dx, sz = z + dz;
                if (sx < 0 || sz < 0 || sx >= GRID || sz >= GRID) continue;
                int at = sz * GRID + sx; if (cells[at] == null || cells[at].isVoid()) continue;
                double w = (2 - Math.abs(dx)) * (2 - Math.abs(dz));
                regions[biomeKeys[at]][index] += w; regionWeight += w;
                if (isWater(cells[at].color())) wetness[index] += w;
            }
            if (regionWeight > 0) {
                for (var region : regions) region[index] /= regionWeight;
                wetness[index] /= regionWeight;
            }
            wetness[index] = wetness[index] * .45 + (cells[index] != null && isWater(cells[index].color()) ? .55 : 0);
            double height = 0, weight = 0;
            for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                int sx = x + dx, sz = z + dz;
                if (sx < 0 || sz < 0 || sx >= GRID || sz >= GRID) continue;
                var cell = cells[sz * GRID + sx]; if (cell == null || cell.isVoid()) continue;
                if (SurfaceData.structure(surfaces.kind(originX + (sx - PAD) * AtlasData.CELL + 2,
                    originZ + (sz - PAD) * AtlasData.CELL + 2))) continue;
                double w = (3 - Math.abs(dx)) * (3 - Math.abs(dz));
                height += cell.height() * w; weight += w;
            }
            elevations[z * GRID + x] = weight == 0 ? 64 : height / weight;
        }
    }
    public int[] render(boolean borders) {
        return renderPart(0, 0, AtlasData.SPAN, 1, borders);
    }
    public int[] renderPart(int offsetX, int offsetZ, int span, int density, boolean borders) {
        return rasterPart(offsetX, offsetZ, span, density, borders).colors;
    }
    public Raster rasterPart(int offsetX, int offsetZ, int span, int density, boolean borders) {
        int size = span * density + GUTTER * 2;
        int[] pixels = new int[size * size];
        short[] owners = new short[pixels.length];
        String[] biomes = new String[pixels.length];
        boolean[] water = new boolean[pixels.length];
        boolean[] sourceColors = new boolean[pixels.length];
        byte[] materials = new byte[pixels.length];
        for (int pz = 0; pz < size; pz++) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            for (int px = 0; px < size; px++) {
            double lx = offsetX + (px - GUTTER + .5) / density, lz = offsetZ + (pz - GUTTER + .5) / density;
            var sample = sample(lx, lz); if (sample == null) continue;
            int index = pz * size + px;
            double wx = originX + lx, wz = originZ + lz;
            int packed = surface(wx, wz), kind = SurfaceData.kind(packed);
            boolean empty = kind == SurfaceData.VOID || kind == 0 && sample.empty;
            boolean wet = kind == SurfaceData.WATER || kind == 0 && sample.water > .5;
            int color = empty ? VOID_COLOR : kind == 0 ? (wet ? water(sample, wx, wz) : land(sample, wx, wz, true))
                : detailed(sample, packed, wx, wz, density);
            double fade = FogPaint.reveal(sample.reveal, wx, wz);
            if (fade < 1) color = mix(color, 0xA9BAB0, (1 - fade) * .5);
            int alpha = (int) (255 * fade);
            int owner = plates == null ? sample.owner : plates.owner(lx, lz);
            pixels[index] = alpha << 24 | color; biomes[index] = empty ? null : plates == null ? sample.biome : plates.id(owner);
            water[index] = wet; materials[index] = (byte) (empty ? SurfaceData.VOID : kind);
            sourceColors[index] = SurfaceData.sampled(packed) || nativePalette(sample);
            owners[index] = empty ? 0 : (short) (owner + 1);
            }
        }
        float[] distance = new float[pixels.length];
        java.util.Arrays.fill(distance, 1000);
        if (borders) {
            for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
                int at = z * size + x; if (biomes[at] == null) continue;
                if (x + 1 < size && biomes[at + 1] != null && !biomes[at].equals(biomes[at + 1])) distance[at] = distance[at + 1] = .5f;
                if (z + 1 < size && biomes[at + size] != null && !biomes[at].equals(biomes[at + size])) distance[at] = distance[at + size] = .5f;
            }
            for (int z = 1; z < size; z++) for (int x = 1; x < size; x++) {
                int at = z * size + x;
                distance[at] = Math.min(distance[at], Math.min(distance[at - 1] + 1, Math.min(distance[at - size] + 1, distance[at - size - 1] + 1.4142f)));
            }
            for (int z = size - 2; z >= 0; z--) for (int x = size - 2; x >= 0; x--) {
                int at = z * size + x;
                distance[at] = Math.min(distance[at], Math.min(distance[at + 1] + 1, Math.min(distance[at + size] + 1, distance[at + size + 1] + 1.4142f)));
            }
        }
        for (int z = 1; z < size; z++) for (int x = 1; x < size; x++) {
            int at = z * size + x; if (biomes[at] == null) continue;
            boolean coast = biomes[at - 1] != null && water[at] != water[at - 1]
                || biomes[at - size] != null && water[at] != water[at - size];
            boolean foliage = materials[at] == SurfaceData.LEAVES || materials[at - 1] == SurfaceData.LEAVES
                || materials[at - size] == SurfaceData.LEAVES;
            if (!foliage && !coast && materials[at] != 0 && (materials[at] != materials[at - 1] && materials[at - 1] != 0
                || materials[at] != materials[at - size] && materials[at - size] != 0))
                pixels[at] = pixels[at] & 0xFF000000 | mix(pixels[at],
                    materials[at] == SurfaceData.END_STONE ? 0x8F9164 : sourceColors[at] ? 0x20212D : 0x405644,
                    materials[at] == SurfaceData.END_STONE ? .32 : materials[at] == SurfaceData.ROOF
                        || SurfaceData.structure(materials[at]) ? .24 : .09);
            if (borders && distance[at] < 2.8) {
                double soft = Math.clamp((distance[at] - 1.55) / 1.1, 0, 1);
                double strength = (1 - soft * soft * (3 - 2 * soft)) * .72;
                pixels[at] = pixels[at] & 0xFF000000 | mix(pixels[at], sourceColors[at] ? 0x242333 : 0x345645, strength);
            }
            if (coast) pixels[at] = pixels[at] & 0xFF000000 | (sourceColors[at]
                ? tone(pixels[at], 1.06) : mix(pixels[at], water[at] ? 0x3A929D : 0xD3CC9A, .45));
        }
        return new Raster(pixels, owners, size, originX, originZ);
    }
    private Sample sample(double x, double z) {
        double gx = x / AtlasData.CELL - .5 + PAD, gz = z / AtlasData.CELL - .5 + PAD;
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        double fx = gx - ix, fz = gz - iz;
        int nearest = (int) Math.floor(z / AtlasData.CELL + PAD) * GRID + (int) Math.floor(x / AtlasData.CELL + PAD);
        if (cells[nearest] == null) return null;
        int[] indices = {iz * GRID + ix, iz * GRID + ix + 1, (iz + 1) * GRID + ix, (iz + 1) * GRID + ix + 1};
        double[] weights = {(1 - fx) * (1 - fz), fx * (1 - fz), (1 - fx) * fz, fx * fz};
        int dominant = biomeKeys[nearest]; double best = 0;
        for (int j = 0; j < 4; j++) best += regions[dominant][indices[j]] * weights[j];
        for (int region = 0; region < regions.length; region++) {
            double weight = 0;
            for (int j = 0; j < 4; j++) weight += regions[region][indices[j]] * weights[j];
            if (weight > best + 1e-9) { best = weight; dominant = region; }
        }
        double height = 0, dx = 0, dz = 0, sum = 0, wet = 0, reveal = 0;
        int waterColor = 0x438F99; double colorWeight = 0;
        for (int j = 0; j < 4; j++) {
            int index = indices[j]; if (cells[index] == null) continue;
            double w = weights[j]; sum += w; height += elevations[index] * w;
            reveal += explored[index] * w;
            wet += wetness[index] * w;
            dx += (elevations[index + 1] - elevations[index - 1]) * w / (2 * AtlasData.CELL);
            dz += (elevations[index + GRID] - elevations[index - GRID]) * w / (2 * AtlasData.CELL);
            if (isWater(cells[index].color()) && w > colorWeight) { colorWeight = w; waterColor = cells[index].color(); }
        }
        String biome = biomeNames[dominant];
        boolean forest = biome.contains("forest") || biome.contains("jungle") || biome.contains("taiga") || biome.contains("grove") || biome.contains("mangrove");
        boolean cold = biome.contains("snow") || biome.contains("frozen") || biome.contains("ice");
        int owner = nearest;
        if (biomeKeys[owner] != dominant || cells[owner].isVoid()) {
            owner = -1;
            double distance = Double.MAX_VALUE;
            for (int oz = -2; oz <= 2; oz++) for (int ox = -2; ox <= 2; ox++) {
                int at = nearest + oz * GRID + ox;
                if (biomeKeys[at] != dominant || cells[at].isVoid()) continue;
                double d = Math.pow(at % GRID - gx, 2) + Math.pow(at / GRID - gz, 2);
                if (d < distance) { distance = d; owner = at; }
            }
        }
        return new Sample(biome, wet / sum > .5 ? waterColor : biomeColors[dominant], height / sum, dx / sum, dz / sum, wet / sum, reveal, forest, cold, cells[nearest].isVoid(), owner);
    }
    private static int land(Sample s, double x, double z, boolean illustrativeTrees) {
        if (nativePalette(s)) {
            int color = nativeBase(s.color);
            double slope = Math.hypot(s.dx, s.dz), light = (-s.dx - s.dz) / Math.sqrt(1 + slope * slope);
            color = mix(color, light > 0 ? 0xDFE4ED : 0x171921, Math.abs(light) * .26);
            if (illustrativeTrees && s.forest) {
                double crowns = noise(x / 6, z / 6);
                color = mix(color, crowns > 0 ? 0xD7DAEB : 0x171921, Math.abs(crowns) * .13);
            }
            return color;
        }
        double slope = Math.hypot(s.dx, s.dz);
        double wash = noise(x / 72, z / 72);
        int color = mix(s.color, 0xB4BE8C, (wash + 1) * .024);
        double elevation = Math.clamp((s.height - 68) / 115, 0, .28);
        color = mix(color, s.cold ? 0xEAF2E5 : 0xC3CB96, elevation);

        double light = (-s.dx * .75 - s.dz * .95) / Math.sqrt(1 + slope * slope);
        double stepped = Math.rint(light * 5) / 5;
        color = mix(color, stepped > 0 ? 0xDEE8B5 : 0x315746, Math.abs(stepped) * .29);
        double bands = (s.height + noise(x / 110, z / 110) * 1.5) / 10;
        double phase = bands - Math.floor(bands);
        double lineDistance = Math.min(phase, 1 - phase) * 10 / Math.max(.05, slope);
        if (slope > .17) {
            if (lineDistance < .65) color = mix(color, 0x3E5341, Math.min(.48, slope * .45));
            else if (phase < .23) color = mix(color, 0xDAD19B, .12);
        }
        if (slope > .6) {
            double rock = Math.clamp((slope - .6) * .45, 0, .38);
            color = mix(color, light < 0 ? 0x536053 : 0xADAA85, rock);
            if (lineDistance < 1.2 && phase > .5) color = mix(color, 0x304437, .25);
        }
        if (illustrativeTrees && s.forest && !s.cold && slope < 1.3) color = canopy(color, x, z, s.biome);
        if (s.water > .03 && !s.cold) color = mix(color, 0xCCBF89, Math.min(.65, s.water * 1.3));
        double grain = noise(x / 3.5, z / 3.5);
        color = mix(color, grain > 0 ? 0xE7DCAE : 0x53604D, Math.abs(grain) * .025);
        return color;
    }
    private static int water(Sample s, double x, double z) {
        if (nativePalette(s)) return mix(nativeBase(s.color), 0x171923, .08 + noise(x / 48, z / 48) * .025);
        int color = mix(s.color, 0x225B71, .12);
        double wash = noise(x / 48, z / 48) * .055 + noise(x / 140, z / 140) * .055;
        color = mix(color, wash > 0 ? 0x78B7B4 : 0x234E63, Math.abs(wash));
        if (s.water < .97) color = mix(color, 0x7EB6AD, (.97 - s.water) * 1.35);
        return color;
    }
    private int surface(double x, double z) {
        int ix = (int) Math.floor(x - .5), iz = (int) Math.floor(z - .5);
        double fx = x - .5 - ix, fz = z - .5 - iz;
        int chosen = 0; double best = 0, known = 0;
        for (int corner = 0; corner < 4; corner++)
            if (surfaces.kind(ix + (corner & 1), iz + (corner >> 1)) != 0)
                known += ((corner & 1) == 0 ? 1 - fx : fx) * (corner < 2 ? 1 - fz : fz);
        for (int candidate = 0; candidate < 4; candidate++) {
            int packed = surfaces.packed(ix + (candidate & 1), iz + (candidate >> 1)), kind = SurfaceData.kind(packed);
            if (kind == 0) continue;
            double weight = 0;
            for (int corner = 0; corner < 4; corner++)
                if (surfaces.kind(ix + (corner & 1), iz + (corner >> 1)) == kind)
                    weight += ((corner & 1) == 0 ? 1 - fx : fx) * (corner < 2 ? 1 - fz : fz);
            if (weight > best) { best = weight; chosen = packed; }
        }
        if (known < .5) return 0;
        int kind = SurfaceData.kind(chosen), flags = chosen & 0xFF000000;
        double r = 0, g = 0, b = 0, sum = 0;
        for (int corner = 0; corner < 4; corner++) {
            int packed = surfaces.packed(ix + (corner & 1), iz + (corner >> 1));
            if (SurfaceData.kind(packed) != kind) continue;
            double weight = ((corner & 1) == 0 ? 1 - fx : fx) * (corner < 2 ? 1 - fz : fz);
            r += (packed >> 16 & 255) * weight; g += (packed >> 8 & 255) * weight; b += (packed & 255) * weight; sum += weight;
            flags |= packed & 0x20000000;
        }
        if (sum > 0) chosen = flags | (int) (r / sum) << 16 | (int) (g / sum) << 8 | (int) (b / sum);
        double cover = crown(x, z);
        if (kind == SurfaceData.LEAVES && cover < .48) return SurfaceData.GROUND << 24
            | (SurfaceData.sampled(chosen) ? 0x20000000 | mix(chosen, 0x202435, .3) : 0);
        if (cover >= .48 && kind == SurfaceData.GROUND) {
            for (int dz = -1; dz <= 2; dz++) for (int dx = -1; dx <= 2; dx++) {
                int leaf = surfaces.packed(ix + dx, iz + dz);
                if (SurfaceData.kind(leaf) == SurfaceData.LEAVES) return leaf;
            }
        }
        return chosen;
    }
    private void smoothFoliage() {
        int[] kernel = {1, 6, 15, 20, 15, 6, 1};
        double[] heights = new double[crowns.length], weights = new double[crowns.length];
        for (int z = 0; z < DETAIL_GRID; z++) for (int x = 3; x < DETAIL_GRID - 3; x++) {
            int at = z * DETAIL_GRID + x;
            for (int dx = -3; dx <= 3; dx++) {
                int wx = originX - 24 + x + dx, wz = originZ - 24 + z;
                if (surfaces.kind(wx, wz) != SurfaceData.LEAVES) continue;
                heights[at] += surfaces.top(wx, wz) * kernel[dx + 3]; weights[at] += kernel[dx + 3];
            }
        }
        for (int z = 3; z < DETAIL_GRID - 3; z++) for (int x = 3; x < DETAIL_GRID - 3; x++) {
            double height = 0, weight = 0;
            for (int dz = -3; dz <= 3; dz++) {
                int at = (z + dz) * DETAIL_GRID + x;
                height += heights[at] * kernel[dz + 3]; weight += weights[at] * kernel[dz + 3];
            }
            if (weight > 0) foliageHeights[z * DETAIL_GRID + x] = height / weight;
        }
    }
    private double crown(double x, double z) { return field(crowns, x, z); }
    private double field(double[] values, double x, double z) {
        double gx = x - originX + 23.5, gz = z - originZ + 23.5;
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        double fx = gx - ix, fz = gz - iz;
        int i = iz * DETAIL_GRID + ix;
        return (values[i] * (1 - fx) + values[i + 1] * fx) * (1 - fz)
            + (values[i + DETAIL_GRID] * (1 - fx) + values[i + DETAIL_GRID + 1] * fx) * fz;
    }
    private double height(double x, double z, boolean top, double fallback) {
        int ix = (int) Math.floor(x - .5), iz = (int) Math.floor(z - .5);
        double fx = x - .5 - ix, fz = z - .5 - iz, sum = 0, result = 0;
        for (int i = 0; i < 4; i++) {
            int sx = ix + (i & 1), sz = iz + (i >> 1);
            int kind = surfaces.kind(sx, sz);
            if (kind == 0 || kind == SurfaceData.VOID || !top && SurfaceData.structure(kind)) continue;
            double w = ((i & 1) == 0 ? 1 - fx : fx) * (i < 2 ? 1 - fz : fz);
            sum += w; result += (top ? surfaces.top(sx, sz) : surfaces.ground(sx, sz)) * w;
        }
        return sum == 0 ? fallback : result / sum;
    }
    private int detailed(Sample sample, int packed, double x, double z, int density) {
        int kind = SurfaceData.kind(packed), rgb = packed & 0xFFFFFF;
        double ground = height(x, z, false, sample.height), top = height(x, z, true, ground);
        if ((SurfaceData.sampled(packed) || nativePalette(sample)) && kind != SurfaceData.END_STONE)
            return nativeDetail(sample, packed, x, z, density, ground, top);
        if (kind == SurfaceData.LEAVES) return foliage(mix(sample.biome.contains("cherry") ? 0xCBA8B3
            : sample.biome.contains("taiga") ? 0x668F78 : 0x72904D, rgb, .12), x, z);
        if (kind == SurfaceData.WATER) {
            double depth = Math.clamp((top - ground) / 22, 0, 1);
            return mix(mix(0x70AEA5, 0x296D83, Math.sqrt(depth)), water(sample, x, z), .12);
        }
        if (kind == SurfaceData.LAVA) return mix(0xDC9058, 0xB65938, noise(x / 3, z / 3) * .25 + .25);
        if (SurfaceData.structure(kind)) {
            int color = kind == SurfaceData.OBSIDIAN ? mix(0x29223D, rgb, .18) : mix(rgb, 0x706C80, .12);
            double dx = height(x + 1, z, true, top) - height(x - 1, z, true, top);
            double dz = height(x, z + 1, true, top) - height(x, z - 1, true, top);
            double light = (-dx - dz) / Math.sqrt(4 + dx * dx + dz * dz);
            return mix(color, light > 0 ? 0x8B819D : 0x100D1D, Math.abs(light) * .3);
        }
        boolean raised = kind == SurfaceData.ROOF;
        double fallback = raised ? top : ground;
        double dx = (height(x + 1, z, raised, fallback) - height(x - 1, z, raised, fallback)) * .5;
        double dz = (height(x, z + 1, raised, fallback) - height(x, z - 1, raised, fallback)) * .5;
        double slope = Math.hypot(dx, dz), light = (-dx * .75 - dz) / Math.sqrt(1 + slope * slope);
        if (kind == SurfaceData.END_STONE) {
            int color = mix(0xE5DFA6, 0xF5EDBB, (noise(x / 24, z / 24) + 1) * .035);
            color = mix(color, light > 0 ? 0xFFF4C4 : 0x888763, Math.abs(light) * .22);
            double phase = ground / 5 - Math.floor(ground / 5);
            double distance = Math.min(phase, 1 - phase) * 5 / Math.max(.1, slope);
            if (slope > .22 && distance < .42 / Math.sqrt(density))
                color = mix(color, 0x939568, .28);
            return color;
        }
        int color = land(sample, x, z, false);
        color = switch (kind) {
            case SurfaceData.ROOF -> mix(rgb, 0xC3AF82, .30);
            case SurfaceData.PATH -> mix(0xC8B585, rgb, .14);
            case SurfaceData.ROCK -> mix(0xA2A68F, rgb, .25);
            case SurfaceData.SAND -> mix(0xD9CC9D, rgb, .16);
            case SurfaceData.SNOW -> 0xDEE7DB;
            case SurfaceData.ICE -> 0x8CB5BA;
            case SurfaceData.CROP -> 0xB8B66F;
            default -> color;
        };
        color = mix(color, light > 0 ? 0xDFE3B6 : 0x334F43, Math.abs(light) * (raised ? .32 : .19));
        if (kind == SurfaceData.ROOF && density > 1) {
            double rows = z / 1.5, seam = Math.abs(rows - Math.rint(rows));
            if (seam < .09) color = mix(color, 0x655B45, .17);
        } else if (kind == SurfaceData.CROP && density > 1) {
            color = mix(color, 0x658049, Math.abs(Math.sin(x * Math.PI)) * .30);
        } else if (kind == SurfaceData.GROUND || kind == SurfaceData.ROCK) {
            double phase = ground / 5 - Math.floor(ground / 5);
            double contour = Math.min(phase, 1 - phase) * 5 / Math.max(.1, slope);
            double ink = 1 - Math.clamp((contour - .08) * density, 0, 1);
            if (slope > .3) color = mix(color, 0x506445, ink * .30);
            double shadow = height(x - 1.3, z - 1.6, true, top) - top;
            if (shadow > 2) color = mix(color, 0x3F5D48, Math.min(.20, shadow * .025));
        }
        return color;
    }
    private static boolean nativePalette(Sample sample) {
        return !sample.biome.startsWith("minecraft:") || (sample.color & SAMPLED_FLAG) != 0;
    }
    private static int nativeBase(int rgb) {
        int light = ((rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255)) / 10;
        return mix(rgb, light << 16 | light << 8 | light, .03);
    }
    private int foliage(int color, double x, double z) {
        double west = field(foliageHeights, x - 1.5, z), east = field(foliageHeights, x + 1.5, z);
        double north = field(foliageHeights, x, z - 1.5), south = field(foliageHeights, x, z + 1.5);
        double dx = (east - west) / 3, dz = (south - north) / 3;
        double light = (-dx * .75 - dz) / Math.sqrt(1 + dx * dx + dz * dz);
        double rim = crown(x + 1.5, z + 1.5) - crown(x - 1.5, z - 1.5);
        double valley = (west + east + north + south) / 4 - field(foliageHeights, x, z);
        double shade = .10 * smooth((light - .08) / .32) - .19 * smooth((-light - .10) / .38);
        return tone(color, 1 + shade + rim * .10 - .10 * smooth((valley - .12) / .4));
    }
    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1); return t * t * (3 - 2 * t);
    }
    private static int tone(int rgb, double factor) {
        return (int) Math.clamp((rgb >> 16 & 255) * factor, 0, 255) << 16
            | (int) Math.clamp((rgb >> 8 & 255) * factor, 0, 255) << 8 | (int) Math.clamp((rgb & 255) * factor, 0, 255);
    }
    private int nativeDetail(Sample sample, int packed, double x, double z, int density, double ground, double top) {
        int kind = SurfaceData.kind(packed), rgb = packed & 0xFFFFFF;
        if (rgb == 0 && !SurfaceData.sampled(packed)) rgb = sample.color;
        int color = nativeBase(rgb);
        if (kind == SurfaceData.CAVE_WALL) return tone(color, .55);
        if (kind == SurfaceData.LEAVES) return foliage(color, x, z);
        if (kind == SurfaceData.WATER)
            return mix(color, 0x111322, Math.clamp((top - ground) / 50, 0, .28));
        if (kind == SurfaceData.LAVA) return mix(color, 0xFFF1CF, .04 + noise(x / 4, z / 4) * .02);
        boolean raised = kind == SurfaceData.ROOF || SurfaceData.structure(kind);
        double fallback = raised ? top : ground;
        double dx = (height(x + 1, z, raised, fallback) - height(x - 1, z, raised, fallback)) * .5;
        double dz = (height(x, z + 1, raised, fallback) - height(x, z - 1, raised, fallback)) * .5;
        double slope = Math.hypot(dx, dz), light = (-dx * .75 - dz) / Math.sqrt(1 + slope * slope);
        color = mix(color, light > 0 ? 0xDDE1EB : 0x161822, Math.abs(light) * (raised ? .25 : .18));
        if (!raised) {
            double phase = ground / 5 - Math.floor(ground / 5);
            double contour = Math.min(phase, 1 - phase) * 5 / Math.max(.1, slope);
            if (slope > .3 && contour < .45 / Math.sqrt(density)) color = mix(color, 0x20212D, .13);
            double shadow = height(x - 1.3, z - 1.6, true, top) - top;
            if (shadow > 2) color = mix(color, 0x141621, Math.min(.2, shadow * .025));
        }
        return color;
    }
    private static int canopy(int ground, double x, double z, String biome) {
        int cx = (int) Math.floor(x / 23), cz = (int) Math.floor(z / 23);
        double best = -1, shade = 0, variant = 0;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int sx = cx + dx, sz = cz + dz;
            double seed = hash(sx, sz);
            if (seed < .1) continue;
            double centerX = (sx + .5) * 23 + (hash(sx + 71, sz) - .5) * 13;
            double centerZ = (sz + .5) * 23 + (hash(sx, sz - 41) - .5) * 13;
            double rx = 9 + seed * 7, rz = 8 + hash(sx + 12, sz + 7) * 7;
            double nx = (x - centerX) / rx, nz = (z - centerZ) / rz;
            double angle = Math.atan2(nz, nx);
            double radius = Math.sqrt(nx * nx + nz * nz);
            double edge = 1 + Math.sin(angle * 5 + seed * 9) * .085 + Math.cos(angle * 3) * .06;
            double depth = edge - radius;
            if (depth > best) { best = depth; shade = (-nx - nz) * .45; variant = seed; }
        }
        if (best < 0) return ground;
        if (best < .07) return mix(ground, 0x3F583E, .34);
        boolean cherry = biome.contains("cherry"), taiga = biome.contains("taiga");
        int leaf = cherry ? 0xC59FAB : taiga ? 0x698979 : 0x849A57;
        leaf = mix(leaf, variant > .5 ? 0xAFB16D : 0x526F49, Math.abs(variant - .5) * .28);
        leaf = mix(leaf, shade > 0 ? 0xCBCB89 : 0x3D5B43, Math.abs(Math.rint(shade * 4) / 4) * .2);
        return mix(ground, leaf, .63);
    }
    public static int netherColor(String biome) {
        return switch (biome) {
            case "minecraft:crimson_forest" -> 0x9E575C;
            case "minecraft:warped_forest" -> 0x528B85;
            case "minecraft:soul_sand_valley" -> 0x857B72;
            case "minecraft:basalt_deltas" -> 0x666875;
            case "minecraft:nether_wastes" -> 0x9C685A;
            default -> 0;
        };
    }
    public static boolean isWater(int color) {
        return (color & WATER_FLAG) != 0 || color == 0x245D70 || color == 0x327F90 || color == 0x3F969B || color == 0x438F99 || color == 0x81ADB3
            || color == 0x245A68 || color == 0x317887 || color == 0x388A8F || color == 0x408B91;
    }
    public static int mix(int a, int b, double weight) {
        double t = Math.clamp(weight, 0, 1);
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
    private static double hash(int x, int z) {
        long value = (long) x * 0x632BE59BD9B4E019L ^ (long) z * 0x9E3779B97F4A7C15L;
        value = (value ^ value >>> 30) * 0xBF58476D1CE4E5B9L;
        value = (value ^ value >>> 27) * 0x94D049BB133111EBL;
        return (value >>> 11) * 0x1.0p-53;
    }
    private static double noise(double x, double z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz; fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = hash(ix, iz) * (1 - fx) + hash(ix + 1, iz) * fx;
        double b = hash(ix, iz + 1) * (1 - fx) + hash(ix + 1, iz + 1) * fx;
        return (a * (1 - fz) + b * fz) * 2 - 1;
    }
}
