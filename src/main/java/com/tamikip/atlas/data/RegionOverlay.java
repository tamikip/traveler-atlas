package com.tamikip.atlas.data;

import java.util.*;

public final class RegionOverlay {
    @FunctionalInterface public interface Resolver { String at(int x, int z); }
    private static final class Tile {
        final String[] ids = new String[AtlasData.SIZE * AtlasData.SIZE];
        long revision = -1;
        List<AtlasData.Label> labels = List.of();
    }
    private final Resolver resolver;
    private final LinkedHashMap<Long, Tile> cache = new LinkedHashMap<>(16, .75f, true);
    public RegionOverlay(Resolver resolver) { this.resolver = resolver; }
    private Tile tile(int x, int z) {
        var tile = cache.computeIfAbsent(AtlasData.key(x, z), ignored -> new Tile());
        while (cache.size() > 96) cache.remove(cache.keySet().iterator().next());
        return tile;
    }
    public synchronized String id(int x, int z) {
        var tile = tile(Math.floorDiv(x, AtlasData.SPAN), Math.floorDiv(z, AtlasData.SPAN));
        int at = Math.floorMod(z, AtlasData.SPAN) / AtlasData.CELL * AtlasData.SIZE + Math.floorMod(x, AtlasData.SPAN) / AtlasData.CELL;
        if (tile.ids[at] == null) tile.ids[at] = Objects.requireNonNull(resolver.at(
            Math.floorDiv(x, AtlasData.CELL) * AtlasData.CELL + 2, Math.floorDiv(z, AtlasData.CELL) * AtlasData.CELL + 2));
        return tile.ids[at];
    }
    public synchronized List<AtlasData.Label> labels(AtlasData.Tile source) {
        var tile = tile(source.x, source.z);
        if (tile.revision == source.revision) return tile.labels;
        var groups = new LinkedHashMap<String, List<Integer>>();
        for (int i = 0; i < source.cells.length; i++) if (source.cells[i] != null && !source.cells[i].isVoid()) {
            String id = id(source.x * AtlasData.SPAN + i % AtlasData.SIZE * 4, source.z * AtlasData.SPAN + i / AtlasData.SIZE * 4);
            groups.computeIfAbsent(id, ignored -> new ArrayList<>()).add(i);
        }
        var labels = new ArrayList<AtlasData.Label>();
        groups.forEach((id, indices) -> {
            double cx = indices.stream().mapToInt(i -> i % AtlasData.SIZE).average().orElse(0);
            double cz = indices.stream().mapToInt(i -> i / AtlasData.SIZE).average().orElse(0);
            int nearest = indices.stream().min(Comparator.comparingDouble(i -> Math.pow(i % AtlasData.SIZE - cx, 2)
                + Math.pow(i / AtlasData.SIZE - cz, 2))).orElseThrow();
            labels.add(new AtlasData.Label(id, source.x * AtlasData.SPAN + nearest % AtlasData.SIZE * 4 + 2,
                source.z * AtlasData.SPAN + nearest / AtlasData.SIZE * 4 + 2, indices.size()));
        });
        tile.labels = List.copyOf(labels); tile.revision = source.revision;
        return tile.labels;
    }

    /** Immutable, smoothed ownership field; terrain shading still uses the original biomes. */
    public static final class Field {
        private final String[] ids;
        private final String[] names;
        private final int[] keys;
        private final double[][] weights;
        private final int size, pad;
        public Field(String[] ids, int size, int pad) {
            this.ids = ids; this.size = size; this.pad = pad;
            var palette = new LinkedHashMap<String, Integer>(); keys = new int[ids.length];
            Arrays.fill(keys, -1);
            for (int i = 0; i < ids.length; i++) if (ids[i] != null) keys[i] = palette.computeIfAbsent(ids[i], ignored -> palette.size());
            names = palette.keySet().toArray(String[]::new);
            weights = new double[palette.size()][ids.length];
            for (int z = 1; z < size - 1; z++) for (int x = 1; x < size - 1; x++) {
                int at = z * size + x; double sum = 0;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    int key = keys[at + dz * size + dx]; if (key < 0) continue;
                    double w = (2 - Math.abs(dx)) * (2 - Math.abs(dz)); weights[key][at] += w; sum += w;
                }
                if (sum > 0) for (var values : weights) values[at] /= sum;
            }
        }
        public String id(int owner) { return owner < 0 ? null : ids[owner]; }
        public int owner(double x, double z) {
            int nearest = ((int) Math.floor(z / 4) + pad) * size + (int) Math.floor(x / 4) + pad;
            if (keys[nearest] < 0) return -1;
            double gx = x / 4 - .5 + pad, gz = z / 4 - .5 + pad;
            int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
            double fx = gx - ix, fz = gz - iz;
            int at = iz * size + ix, chosen = keys[nearest];
            var initial = weights[chosen];
            double best = (initial[at] * (1 - fx) + initial[at + 1] * fx) * (1 - fz)
                + (initial[at + size] * (1 - fx) + initial[at + size + 1] * fx) * fz;
            for (int key = 0; key < weights.length; key++) {
                var w = weights[key];
                double v = (w[at] * (1 - fx) + w[at + 1] * fx) * (1 - fz)
                    + (w[at + size] * (1 - fx) + w[at + size + 1] * fx) * fz;
                if (v > best + 1e-9 || Math.abs(v - best) <= 1e-9 && chosen != keys[nearest]
                    && names[key].compareTo(names[chosen]) < 0) { best = v; chosen = key; }
            }
            if (keys[nearest] == chosen) return nearest;
            int owner = nearest; double distance = Double.MAX_VALUE;
            for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                int n = nearest + dz * size + dx; if (keys[n] != chosen) continue;
                double d = Math.pow(n % size - gx, 2) + Math.pow(n / size - gz, 2);
                if (d < distance) { owner = n; distance = d; }
            }
            return owner;
        }
    }
}
