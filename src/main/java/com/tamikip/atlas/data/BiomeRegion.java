package com.tamikip.atlas.data;

import java.util.*;

public final class BiomeRegion {
    public static final int MAX_GAP_BLOCKS = 24;
    private final String biome;
    private final Set<Long> cells;
    private RegionOverlay plates;
    private BiomeRegion(String biome, Set<Long> cells) {
        this.biome = biome; this.cells = Collections.unmodifiableSet(cells);
    }
    public String biome() { return biome; }
    public boolean contains(int x, int z) { return plates == null
        ? cells.contains(AtlasData.key(Math.floorDiv(x, AtlasData.CELL), Math.floorDiv(z, AtlasData.CELL))) : biome.equals(plates.id(x, z)); }
    public static BiomeRegion plate(String id, RegionOverlay plates) {
        var region = new BiomeRegion(id, Set.of()); region.plates = plates; return region;
    }
    public static Search search(AtlasData data, int x, int z) {
        var cell = data.cell(x, z);
        return cell == null || cell.isVoid() ? null : new Search(cell.biome(), Math.floorDiv(x, AtlasData.CELL), Math.floorDiv(z, AtlasData.CELL));
    }
    public static final class Search {
        private record Step(long key, int distance) {}
        private final String biome;
        private final Set<Long> cells = new HashSet<>();
        private final Map<Long, Integer> distances = new HashMap<>();
        private final ArrayDeque<Step> queue = new ArrayDeque<>();
        private BiomeRegion result;
        private Search(String biome, int x, int z) {
            this.biome = biome; long key = AtlasData.key(x, z);
            cells.add(key); distances.put(key, 0); queue.add(new Step(key, 0));
        }
        public String biome() { return biome; }
        public boolean advance(AtlasData data, int budget) {
            if (result != null) return true;
            while (budget-- > 0 && !queue.isEmpty()) {
                var step = queue.remove();
                if (distances.get(step.key) != step.distance) continue;
                int x = (int) (step.key >> 32), z = (int) step.key;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dz == 0) continue;
                    visit(data, x + dx, z + dz, step.distance + (dx != 0 && dz != 0 ? 6 : AtlasData.CELL));
                }
            }
            if (queue.isEmpty()) result = new BiomeRegion(biome, cells);
            return result != null;
        }
        private void visit(AtlasData data, int x, int z, int distance) {
            if (distance > MAX_GAP_BLOCKS + AtlasData.CELL) return;
            long key = AtlasData.key(x, z); if (cells.contains(key)) return;
            var cell = data.cell(x * AtlasData.CELL, z * AtlasData.CELL);
            if (cell == null) return;
            boolean matches = !cell.isVoid() && biome.equals(cell.biome());
            int next = matches ? 0 : distance;
            if (distances.getOrDefault(key, Integer.MAX_VALUE) <= next) return;
            distances.put(key, next);
            if (matches) { cells.add(key); queue.addFirst(new Step(key, 0)); }
            else queue.addLast(new Step(key, next));
        }
        public BiomeRegion result() { return result; }
    }
}
