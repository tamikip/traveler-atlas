package com.tamikip.atlas.data;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

public final class AtlasData implements AutoCloseable {
    public static final int CELL = 4, SIZE = 64, SPAN = CELL * SIZE;
    private static final int MAGIC = 0x41544C31;
    static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        var thread = new Thread(r, "Traveler Atlas IO"); thread.setDaemon(true); return thread;
    });
    public record Cell(String biome, int color, int height) {
        public boolean isVoid() { return color == 0; }
    }
    public record Marker(String id, int x, int y, int z) {
        public String key() { return id + ":" + x + ":" + z; }
    }
    public record Label(String biome, int x, int z, int area) {}
    public static final class Tile {
        public final int x, z;
        public final Cell[] cells = new Cell[SIZE * SIZE];
        public long revision;
        private volatile long written;
        private volatile long queued;
        private long labelRevision = -1;
        private List<Label> labels = List.of();
        Tile(int x, int z) { this.x = x; this.z = z; }
        public List<Label> labels() {
            if (labelRevision == revision) return labels;
            var found = new ArrayList<Label>();
            boolean[] visited = new boolean[cells.length];
            int[] queue = new int[cells.length];
            for (int i = 0; i < cells.length; i++) {
                if (visited[i] || cells[i] == null || cells[i].isVoid()) continue;
                String biome = cells[i].biome;
                int head = 0, tail = 1, sumX = 0, sumZ = 0;
                queue[0] = i; visited[i] = true;
                while (head < tail) {
                    int at = queue[head++], cx = at % SIZE, cz = at / SIZE;
                    sumX += cx; sumZ += cz;
                    int[] neighbors = {cx > 0 ? at - 1 : -1, cx < SIZE - 1 ? at + 1 : -1,
                        cz > 0 ? at - SIZE : -1, cz < SIZE - 1 ? at + SIZE : -1};
                    for (int n : neighbors) if (n >= 0 && !visited[n] && cells[n] != null && !cells[n].isVoid() && cells[n].biome.equals(biome)) {
                        visited[n] = true; queue[tail++] = n;
                    }
                }
                if (tail < 32) continue;
                double centerX = (double) sumX / tail, centerZ = (double) sumZ / tail;
                int best = queue[0]; double distance = Double.MAX_VALUE;
                for (int j = 0; j < tail; j++) {
                    int at = queue[j]; double d = Math.pow(at % SIZE - centerX, 2) + Math.pow(at / SIZE - centerZ, 2);
                    if (d < distance) { best = at; distance = d; }
                }
                found.add(new Label(biome, x * SPAN + best % SIZE * CELL + CELL / 2,
                    z * SPAN + best / SIZE * CELL + CELL / 2, tail));
            }
            labels = List.copyOf(found); labelRevision = revision; return labels;
        }
    }
    private final Path directory;
    private final int minHeight;
    private final boolean end;
    private final java.util.function.UnaryOperator<Cell> recolor;
    private final SurfaceData surfaces;
    private final LinkedHashMap<Long, Tile> tiles = new LinkedHashMap<>(64, .75f, true);
    private final Set<Long> known = new HashSet<>();
    private final Map<String, Marker> markers = new LinkedHashMap<>();
    private volatile boolean markersDirty;
    private long revision;
    private RegionOverlay regions;
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    public AtlasData(Path directory) {
        this(directory, "", Integer.MIN_VALUE);
    }
    public AtlasData(Path directory, String dimension, int minHeight) {
        this(directory, dimension, minHeight, java.util.function.UnaryOperator.identity());
    }
    public AtlasData(Path directory, String dimension, int minHeight, java.util.function.UnaryOperator<Cell> recolor) {
        this.directory = directory; this.minHeight = minHeight; end = dimension.equals("minecraft:the_end");
        this.recolor = recolor;
        surfaces = new SurfaceData(directory, minHeight, end);
        if (!Files.isDirectory(directory)) return;
        try (var files = Files.list(directory)) {
            files.filter(p -> p.getFileName().toString().endsWith(".atlas")).forEach(p -> {
                String[] parts = p.getFileName().toString().replace(".atlas", "").split("_");
                try { if (parts.length == 2) known.add(key(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]))); }
                catch (NumberFormatException ignored) {}
            });
            Path file = directory.resolve("structures.bin");
            if (Files.isRegularFile(file)) try (var input = input(file)) {
                if (input.readInt() != MAGIC) throw new IOException("Unknown marker file version");
                int count = input.readInt();
                if (count < 0 || count > 1000000) throw new IOException("Invalid marker count");
                var loaded = new LinkedHashMap<String, Marker>();
                for (int i = 0; i < count; i++) {
                    var marker = new Marker(input.readUTF(), input.readInt(), input.readInt(), input.readInt());
                    loaded.put(marker.key(), marker);
                }
                markers.putAll(loaded);
            } catch (IOException e) { preserveCorrupt(file, e); }
        } catch (IOException e) { log(e); }
    }
    public static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    public long revision() { return revision; }
    public RegionOverlay regions() { return regions; }
    public void regions(RegionOverlay value) { regions = value; }
    public String regionId(int x, int z) {
        var cell = cell(x, z);
        return cell == null || cell.isVoid() ? null : regions == null ? cell.biome() : regions.id(x, z);
    }
    public List<Label> labels(Tile tile) { return regions == null ? tile.labels() : regions.labels(tile); }
    public SurfaceData surfaces() { return surfaces; }
    public int regionCount() { return known.size(); }
    public List<Long> regionKeys() { return List.copyOf(known); }
    public Collection<Marker> markers() { return Collections.unmodifiableCollection(markers.values()); }
    public boolean discover(Marker marker) {
        if (markers.putIfAbsent(marker.key(), marker) != null) return false;
        markersDirty = true; revision++; return true;
    }
    public Cell cell(int blockX, int blockZ) {
        var tile = tile(Math.floorDiv(blockX, SPAN), Math.floorDiv(blockZ, SPAN), false);
        if (tile == null) return null;
        return tile.cells[Math.floorMod(blockX, SPAN) / CELL + Math.floorMod(blockZ, SPAN) / CELL * SIZE];
    }
    public void put(int blockX, int blockZ, String biome, int color, int height) {
        var tile = tile(Math.floorDiv(blockX, SPAN), Math.floorDiv(blockZ, SPAN), true);
        int index = Math.floorMod(blockX, SPAN) / CELL + Math.floorMod(blockZ, SPAN) / CELL * SIZE;
        var cell = new Cell(biome, color, height);
        if (!cell.equals(tile.cells[index])) { tile.cells[index] = cell; tile.revision++; revision++; }
    }
    public Tile tile(int x, int z, boolean create) {
        long key = key(x, z); var tile = tiles.get(key);
        if (tile != null || (!create && !known.contains(key))) return tile;
        tile = new Tile(x, z);
        Path file = directory.resolve(x + "_" + z + ".atlas");
        if (known.contains(key) && Files.isRegularFile(file)) try (var input = input(file)) {
            if (input.readInt() != MAGIC) throw new IOException("Unknown atlas version");
            var cells = new Cell[SIZE * SIZE];
            for (int i = 0; i < cells.length; i++) if (input.readBoolean()) {
                String biome = input.readUTF(); int color = input.readInt(), height = input.readShort();
                int corrected = height < minHeight ? 0 : end && color == 0xC2BD91 ? 0xE5DFA6 : color;
                int nether = Cartography.netherColor(biome);
                if (corrected != 0 && nether != 0 && (corrected & Cartography.SAMPLED_FLAG) == 0)
                    corrected = (corrected == 0xCD8051 || Cartography.isWater(corrected) ? corrected : nether) | Cartography.SAMPLED_FLAG;
                cells[i] = recolor.apply(new Cell(biome, corrected, height));
                if (cells[i].color != color) { tile.revision++; revision++; }
            }
            System.arraycopy(cells, 0, tile.cells, 0, cells.length);
        } catch (IOException e) { preserveCorrupt(file, e); }
        known.add(key); tiles.put(key, tile);
        if (tiles.size() > 256) {
            var iterator = tiles.entrySet().iterator();
            while (tiles.size() > 256 && iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getKey() != key && entry.getValue().written == entry.getValue().revision) iterator.remove();
            }
        }
        return tile;
    }
    public CompletableFuture<Void> flush() {
        for (var tile : tiles.values()) if (tile.queued != tile.revision) {
            Cell[] snapshot = tile.cells.clone(); long version = tile.revision; tile.queued = version;
            writes = writes.handle((v, e) -> null).thenRunAsync(() -> {
                try {
                    atomicWrite(directory.resolve(tile.x + "_" + tile.z + ".atlas"), output -> {
                        output.writeInt(MAGIC);
                        for (var cell : snapshot) {
                            output.writeBoolean(cell != null);
                            if (cell != null) { output.writeUTF(cell.biome); output.writeInt(cell.color); output.writeShort(cell.height); }
                        }
                    });
                    tile.written = version;
                } catch (IOException e) { tile.queued = tile.written; log(e); }
            }, IO);
        }
        if (markersDirty) {
            var snapshot = List.copyOf(markers.values()); markersDirty = false;
            writes = writes.handle((v, e) -> null).thenRunAsync(() -> {
                try {
                    atomicWrite(directory.resolve("structures.bin"), output -> {
                        output.writeInt(MAGIC); output.writeInt(snapshot.size());
                        for (var m : snapshot) { output.writeUTF(m.id); output.writeInt(m.x); output.writeInt(m.y); output.writeInt(m.z); }
                    });
                } catch (IOException e) { markersDirty = true; log(e); }
            }, IO);
        }
        return CompletableFuture.allOf(writes, surfaces.flush());
    }
    @Override public void close() { flush().join(); }
    interface Writer { void write(DataOutputStream output) throws IOException; }
    static DataInputStream input(Path file) throws IOException {
        return new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))));
    }
    static void atomicWrite(Path file, Writer writer) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try (var output = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) { writer.write(output); }
        try { Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException e) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
    }
    static void preserveCorrupt(Path file, IOException error) {
        log(error);
        try { Files.move(file, file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis())); }
        catch (IOException e) { log(e); }
    }
    static void log(Exception e) { System.getLogger("TravelerAtlas").log(System.Logger.Level.ERROR, "Atlas storage error", e); }
    public static boolean nearBox(double x, double y, double z, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        return x >= minX - 12 && x <= maxX + 12 && z >= minZ - 12 && z <= maxZ + 12 && y >= minY - 8 && y <= maxY + 8;
    }
}
