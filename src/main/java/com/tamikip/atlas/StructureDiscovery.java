package com.tamikip.atlas;

import com.tamikip.atlas.data.AtlasData;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class StructureDiscovery {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final class Session {
        String dimension = "";
        final Set<String> sent = new HashSet<>();
    }
    public static final class Identity extends SavedData {
        final String id;
        Identity() { this(UUID.randomUUID().toString()); setDirty(); }
        Identity(String id) { this.id = id; }
        static final Factory<Identity> FACTORY = new Factory<>(Identity::new,
            (tag, provider) -> tag.contains("id") ? new Identity(tag.getString("id")) : new Identity());
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) { tag.putString("id", id); return tag; }
    }
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { SESSIONS.remove(event.getEntity().getUUID()); }
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0
            || !player.connection.hasChannel(DiscoveryPayload.TYPE)) return;
        var level = player.serverLevel();
        String world = player.server.overworld().getDataStorage().computeIfAbsent(Identity.FACTORY, "traveler_atlas_identity").id;
        String dimension = level.dimension().location().toString();
        var session = SESSIONS.computeIfAbsent(player.getUUID(), ignored -> new Session());
        if (!session.dimension.equals(dimension)) {
            session.dimension = dimension;
            PacketDistributor.sendToPlayer(player, new DiscoveryPayload(world, dimension, "", 0, 0, 0));
            if (player.connection.hasChannel(RealmLayoutPayload.TYPE))
                PacketDistributor.sendToPlayer(player, new RealmLayoutPayload(world, dimension, RealmBridge.describe(level)));
        }
        var position = player.chunkPosition();
        var starts = new HashSet<StructureStart>();
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            var chunk = level.getChunkSource().getChunkNow(position.x + dx, position.z + dz);
            if (chunk == null) continue;
            starts.addAll(chunk.getAllStarts().values());
            chunk.getAllReferences().forEach((structure, references) -> {
                for (long packed : references) {
                    var origin = new ChunkPos(packed);
                    var loaded = level.getChunkSource().getChunkNow(origin.x, origin.z);
                    if (loaded != null) {
                        var start = loaded.getStartForStructure(structure);
                        if (start != null) starts.add(start);
                    }
                }
            });
        }
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var start : starts) {
            if (!start.isValid()) continue;
            var bounds = start.getBoundingBox();
            if (!AtlasData.nearBox(player.getX(), player.getY(), player.getZ(), bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ())) continue;
            var id = registry.getKey(start.getStructure());
            if (id == null) continue;
            var center = bounds.getCenter();
            String key = dimension + ":" + id + ":" + center.getX() + ":" + center.getZ();
            if (!session.sent.add(key)) continue;
            PacketDistributor.sendToPlayer(player, new DiscoveryPayload(world, dimension, id.toString(), center.getX(), center.getY(), center.getZ()));
        }
    }
}
