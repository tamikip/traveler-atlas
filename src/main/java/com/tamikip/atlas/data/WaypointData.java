package com.tamikip.atlas.data;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class WaypointData {
    public record Waypoint(long id, String name, int x, int z) {}
    private static final int MAGIC = 0x41545731;
    private final Path file;
    private final Map<Long, Waypoint> points = new LinkedHashMap<>();
    private long next = 1;
    public WaypointData(Path file) {
        this.file = file;
        if (!Files.isRegularFile(file)) return;
        try (var input = AtlasData.input(file)) {
            if (input.readInt() != MAGIC) throw new IOException("Unknown waypoint format");
            int count = input.readInt();
            if (count < 0 || count > 10000) throw new IOException("Invalid waypoint count");
            for (int i = 0; i < count; i++) {
                var point = new Waypoint(input.readLong(), input.readUTF(), input.readInt(), input.readInt());
                points.put(point.id, point); next = Math.max(next, point.id + 1);
            }
        } catch (IOException error) { points.clear(); AtlasData.preserveCorrupt(file, error); }
    }
    public List<Waypoint> points() { return List.copyOf(points.values()); }
    public Waypoint put(long id, String name, int x, int z) {
        String label = name.strip();
        if (label.isEmpty() || label.length() > 64) throw new IllegalArgumentException("Waypoint name must contain 1-64 characters");
        if (!points.containsKey(id) && points.size() >= 10000) throw new UncheckedIOException(new IOException("Waypoint limit reached"));
        if (id <= 0) id = next++;
        else next = Math.max(next, id + 1);
        var point = new Waypoint(id, label, x, z); var previous = points.put(id, point);
        try { save(); }
        catch (UncheckedIOException error) { if (previous == null) points.remove(id); else points.put(id, previous); throw error; }
        return point;
    }
    public void remove(long id) {
        var previous = points.remove(id); if (previous == null) return;
        try { save(); } catch (UncheckedIOException error) { points.put(id, previous); throw error; }
    }
    private void save() {
        try { AtlasData.atomicWrite(file, out -> {
            out.writeInt(MAGIC); out.writeInt(points.size());
            for (var point : points.values()) {
                out.writeLong(point.id); out.writeUTF(point.name); out.writeInt(point.x); out.writeInt(point.z);
            }
        }); } catch (IOException error) { throw new UncheckedIOException(error); }
    }
}
