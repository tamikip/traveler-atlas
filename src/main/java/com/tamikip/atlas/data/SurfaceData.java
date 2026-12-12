package com.tamikip.atlas.data;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class SurfaceData {
    public static final int GROUND = 1, LEAVES = 2, ROOF = 3, PATH = 4, ROCK = 5,
        SAND = 6, SNOW = 7, CROP = 8, WATER = 9, LAVA = 10, ICE = 11,
        VOID = 12, OBSIDIAN = 13, END_STONE = 14, STONEWORK = 15, CAVE_WALL = 16;
    public static final int SAMPLED = 32;
    private static final int SPAN = AtlasData.SPAN, LEGACY_MAGIC = 0x41545331, MAGIC = 0x41545332;
    public record Source(String state, String biome, boolean fluid) {}
    @FunctionalInterface public interface ColorResolver { int color(Source source, int x, int y, int z, int packed); }
    @FunctionalInterface public interface ColorChange { void changed(int x, int z, int packed); }
    private static final class Region {
        final int[] colors = new int[SPAN * SPAN];
        final short[] ground = new short[SPAN * SPAN], top = new short[SPAN * SPAN];
        final Source[] sources = new Source[SPAN * SPAN];
        final Map<Source, Source> palette = new HashMap<>();
        int recolorCursor = SPAN * SPAN;
        boolean legacy;
        long revision, queued;
        volatile long written;
    }
    public static final class Snapshot {
        private final int x, z, width, height;
        private final int[] colors;
        private final short[] ground, top;
        private final Source[] sources;
        private Snapshot(int x, int z, int width, int height) {
            this.x = x; this.z = z; this.width = width; this.height = height;
            colors = new int[width * height]; ground = new short[colors.length]; top = new short[colors.length];
            sources = new Source[colors.length];
        }
        private int index(int wx, int wz) {
            int dx = wx - x, dz = wz - z;
            return dx < 0 || dz < 0 || dx >= width || dz >= height ? -1 : dz * width + dx;
        }
        public int packed(int wx, int wz) { int i = index(wx, wz); return i < 0 ? 0 : colors[i]; }
        public int kind(int wx, int wz) { return SurfaceData.kind(packed(wx, wz)); }
        public int ground(int wx, int wz) { int i = index(wx, wz); return i < 0 ? 0 : ground[i]; }
        public int top(int wx, int wz) { int i = index(wx, wz); return i < 0 ? 0 : top[i]; }
        public Source source(int wx, int wz) { int i = index(wx, wz); return i < 0 ? null : sources[i]; }
    }
    private final Path directory;
    private final int minHeight;
    private final boolean end;
    private final Set<Long> known = new HashSet<>();
    private final LinkedHashMap<Long, Region> regions = new LinkedHashMap<>(16, .75f, true);
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    SurfaceData(Path root, int minHeight, boolean end) {
        directory = root.resolve("surface"); this.minHeight = minHeight; this.end = end;
        if (!Files.isDirectory(directory)) return;
        try (var files = Files.list(directory)) {
            files.filter(p -> p.toString().endsWith(".surface")).forEach(p -> {
                String[] parts = p.getFileName().toString().replace(".surface", "").split("_");
                try { if (parts.length == 2) known.add(AtlasData.key(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]))); }
                catch (NumberFormatException ignored) {}
            });
        } catch (IOException e) { AtlasData.log(e); }
    }
    private Region region(int x, int z, boolean create) {
        long key = AtlasData.key(x, z);
        var region = regions.get(key);
        if (region != null || !create && !known.contains(key)) return region;
        region = new Region();
        Path file = directory.resolve(x + "_" + z + ".surface");
        if (known.contains(key) && Files.isRegularFile(file)) try (var input = AtlasData.input(file)) {
            int magic = input.readInt();
            if (magic != MAGIC && magic != LEGACY_MAGIC) throw new IOException("Unknown surface version");
            region.legacy = magic == LEGACY_MAGIC;
            Source[] palette = new Source[1];
            if (!region.legacy) {
                int count = input.readInt();
                if (count < 0 || count > SPAN * SPAN) throw new IOException("Invalid material palette size");
                palette = new Source[count + 1];
                for (int i = 1; i <= count; i++) {
                    var source = new Source(input.readUTF(), input.readUTF(), input.readBoolean());
                    palette[i] = source; region.palette.put(source, source);
                }
                region.recolorCursor = 0;
            }
            for (int i = 0; i < region.colors.length; i++) {
                region.colors[i] = input.readInt(); region.ground[i] = input.readShort(); region.top[i] = input.readShort();
                if (!region.legacy) {
                    int index = input.readInt();
                    if (index < 0 || index >= palette.length) throw new IOException("Invalid material palette index");
                    region.sources[i] = palette[index];
                }
                int packed = region.colors[i], rgb = packed & 0xFFFFFF;
                if (packed >>> 24 == GROUND) {
                    int kind = rgb == 0 && region.top[i] < minHeight ? VOID
                        : !end ? GROUND : rgb == 0x191919 ? OBSIDIAN : rgb == 0xF7E9A3 ? END_STONE
                        : rgb == 0x707070 || rgb == 0xA7A7A7 ? STONEWORK : GROUND;
                    if (kind != GROUND) { region.colors[i] = kind << 24 | rgb; region.revision++; }
                }
            }
        } catch (IOException e) {
            AtlasData.preserveCorrupt(file, e); region = new Region();
        }
        known.add(key); regions.put(key, region);
        if (regions.size() > 96) {
            var iterator = regions.entrySet().iterator();
            while (regions.size() > 96 && iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getKey() != key && entry.getValue().revision == entry.getValue().written) iterator.remove();
            }
        }
        return region;
    }
    public long revision(int regionX, int regionZ) {
        var region = region(regionX, regionZ, false);
        return region == null ? 0 : region.revision + 1;
    }
    public static boolean structure(int kind) { return kind == OBSIDIAN || kind == STONEWORK; }
    public static int kind(int packed) { return packed >>> 24 & 31; }
    public static boolean sampled(int packed) { return (packed >>> 24 & SAMPLED) != 0; }
    public void put(int x, int z, int rgb, int kind, int ground, int top) {
        put(x, z, rgb, kind, ground, top, null);
    }
    public void put(int x, int z, int rgb, int kind, int ground, int top, Source source) {
        var region = region(Math.floorDiv(x, SPAN), Math.floorDiv(z, SPAN), true);
        int i = Math.floorMod(z, SPAN) * SPAN + Math.floorMod(x, SPAN), packed = kind << 24 | rgb & 0xFFFFFF;
        if (region.colors[i] == packed && region.ground[i] == ground && region.top[i] == top && Objects.equals(region.sources[i], source)) return;
        region.sources[i] = source == null ? null : region.palette.computeIfAbsent(source, key -> key);
        region.colors[i] = packed; region.ground[i] = (short) ground; region.top[i] = (short) top; region.revision++;
    }
    public void invalidateColors() { regions.values().forEach(region -> region.recolorCursor = 0); }
    public void recolor(ColorResolver resolver, ColorChange listener, long deadline, int limit) {
        for (var entry : regions.entrySet()) {
            var region = entry.getValue();
            if (region.palette.isEmpty()) { region.recolorCursor = region.colors.length; continue; }
            int rx = (int) (entry.getKey() >> 32), rz = (int) (long) entry.getKey();
            while (region.recolorCursor < region.colors.length) {
                if (limit-- <= 0 || System.nanoTime() >= deadline) return;
                int i = region.recolorCursor++;
                var source = region.sources[i];
                if (source == null || !sampled(region.colors[i])) continue;
                int x = rx * SPAN + i % SPAN, z = rz * SPAN + i / SPAN;
                int color = region.colors[i] & 0xFF000000 | resolver.color(source, x, region.top[i], z, region.colors[i]) & 0xFFFFFF;
                if (color == region.colors[i]) continue;
                region.colors[i] = color; region.revision++; listener.changed(x, z, color);
            }
        }
    }
    public Snapshot snapshot(int x, int z, int width, int height) {
        var snapshot = new Snapshot(x, z, width, height);
        for (int rz = Math.floorDiv(z, SPAN); rz <= Math.floorDiv(z + height - 1, SPAN); rz++)
            for (int rx = Math.floorDiv(x, SPAN); rx <= Math.floorDiv(x + width - 1, SPAN); rx++) {
                var region = region(rx, rz, false); if (region == null) continue;
                int minX = Math.max(x, rx * SPAN), maxX = Math.min(x + width, (rx + 1) * SPAN);
                for (int wz = Math.max(z, rz * SPAN); wz < Math.min(z + height, (rz + 1) * SPAN); wz++) {
                    int src = (wz - rz * SPAN) * SPAN + minX - rx * SPAN, dst = (wz - z) * width + minX - x;
                    System.arraycopy(region.colors, src, snapshot.colors, dst, maxX - minX);
                    System.arraycopy(region.ground, src, snapshot.ground, dst, maxX - minX);
                    System.arraycopy(region.top, src, snapshot.top, dst, maxX - minX);
                    System.arraycopy(region.sources, src, snapshot.sources, dst, maxX - minX);
                }
            }
        return snapshot;
    }
    CompletableFuture<Void> flush() {
        for (var entry : regions.entrySet()) {
            var region = entry.getValue();
            if (region.queued == region.revision && region.revision == region.written) continue;
            if (region.queued == region.revision && !writes.isDone()) continue;
            long version = region.revision; region.queued = version;
            int[] colors = region.colors.clone(); short[] ground = region.ground.clone(), top = region.top.clone();
            Source[] sources = region.sources.clone(); boolean legacy = region.legacy;
            long key = entry.getKey(); Path file = directory.resolve((int) (key >> 32) + "_" + (int) key + ".surface");
            writes = writes.handle((v, e) -> null).thenRunAsync(() -> {
                try {
                    Path backup = file.resolveSibling(file.getFileName() + ".v1-backup");
                    if (legacy && Files.exists(file) && !Files.exists(backup)) Files.copy(file, backup);
                    AtlasData.atomicWrite(file, output -> {
                        output.writeInt(MAGIC);
                        var palette = new LinkedHashMap<Source, Integer>();
                        for (var source : sources) if (source != null) palette.computeIfAbsent(source, unused -> palette.size() + 1);
                        output.writeInt(palette.size());
                        for (var source : palette.keySet()) {
                            output.writeUTF(source.state); output.writeUTF(source.biome); output.writeBoolean(source.fluid);
                        }
                        for (int i = 0; i < colors.length; i++) {
                            output.writeInt(colors[i]); output.writeShort(ground[i]); output.writeShort(top[i]);
                            output.writeInt(sources[i] == null ? 0 : palette.get(sources[i]));
                        }
                    });
                    region.written = version;
                } catch (IOException e) { AtlasData.log(e); }
            }, AtlasData.IO);
        }
        return writes;
    }
}
