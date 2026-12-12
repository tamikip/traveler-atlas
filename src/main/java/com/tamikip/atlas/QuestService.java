package com.tamikip.atlas;

import com.tamikip.atlas.data.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class QuestService {
    private record Search(String id, QuestDefinition definition, BlockPos origin, int due) {}
    private static final Map<UUID, Search> SEARCHES = new HashMap<>();
    private static final Map<UUID, Integer> REQUESTS = new HashMap<>();
    private static final Map<UUID, Integer> SYNCS = new HashMap<>();
    public static final class Progress extends SavedData {
        private final Map<UUID, Map<String, AncientQuest>> players = new HashMap<>();
        private final Map<UUID, Map<String, String>> goals = new HashMap<>();
        public static final Factory<Progress> FACTORY = new Factory<>(Progress::new, Progress::load);
        public AncientQuest get(UUID id) { return get(id, QuestDefinition.ANCIENT); }
        public AncientQuest get(UUID player, String quest) { return players.getOrDefault(player, Map.of()).getOrDefault(quest, AncientQuest.EMPTY); }
        void put(UUID player, QuestDefinition quest, AncientQuest state) {
            players.computeIfAbsent(player, k -> new HashMap<>()).put(quest.id(), state);
            goals.computeIfAbsent(player, k -> new HashMap<>()).put(quest.id(), quest.goal().toString()); setDirty();
        }
        void reconcile(UUID player, QuestDefinition quest) {
            var state = get(player, quest.id()); if (state.stage() != AncientQuest.ACTIVE) return;
            String previous = goals.getOrDefault(player, Map.of()).getOrDefault(quest.id(), "");
            boolean legacy = previous.isEmpty() && quest.id().equals(QuestDefinition.ANCIENT) && quest.goal().type().equals("structure")
                && quest.goal().structure().equals("minecraft:ancient_city") && quest.goal().dimension().equals("minecraft:overworld");
            if (legacy) put(player, quest, state);
            else if (!previous.equals(quest.goal().toString())) put(player, quest, AncientQuest.EMPTY);
        }
        public static Progress load(CompoundTag tag, HolderLookup.Provider registries) {
            var data = new Progress();
            for (var value : tag.getList("players", Tag.TAG_COMPOUND)) {
                var player = (CompoundTag) value; if (!player.hasUUID("id")) continue; UUID id = player.getUUID("id");
                if (player.contains("quests")) for (var q : player.getList("quests", Tag.TAG_COMPOUND)) data.loadRow(id, (CompoundTag) q, ((CompoundTag) q).getString("quest"));
                else data.loadRow(id, player, QuestDefinition.ANCIENT);
            }
            return data;
        }
        private void loadRow(UUID id, CompoundTag row, String quest) {
            if (ResourceLocation.tryParse(quest) == null) return;
            int stage = row.getInt("stage");
            if (stage == AncientQuest.ACTIVE || stage == AncientQuest.COMPLETE || stage == AncientQuest.NOT_FOUND) {
                players.computeIfAbsent(id, k -> new HashMap<>()).put(quest, new AncientQuest(stage, row.getInt("x"), row.getInt("y"), row.getInt("z"), row.getLong("origin"), Math.max(0, row.getInt("progress"))));
                goals.computeIfAbsent(id, k -> new HashMap<>()).put(quest, row.getString("goal"));
            }
        }
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var list = new ListTag();
            players.forEach((id, quests) -> {
                var player = new CompoundTag(); player.putUUID("id", id); var rows = new ListTag();
                quests.forEach((quest, q) -> {
                    var row = new CompoundTag(); row.putString("quest", quest); row.putInt("stage", q.stage());
                    row.putInt("x", q.x()); row.putInt("y", q.y()); row.putInt("z", q.z()); row.putLong("origin", q.origin()); row.putInt("progress", q.progress());
                    row.putString("goal", goals.getOrDefault(id, Map.of()).getOrDefault(quest, "")); rows.add(row);
                });
                player.put("quests", rows); list.add(player);
            });
            tag.put("players", list); return tag;
        }
    }
    public static Progress data(ServerLevel level) { return level.getServer().overworld().getDataStorage().computeIfAbsent(Progress.FACTORY, "traveler_atlas_quests"); }
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID(); SEARCHES.remove(id); REQUESTS.remove(id); SYNCS.remove(id);
    }
    public static void datapackSync(OnDatapackSyncEvent event) { event.getRelevantPlayers().forEach(QuestService::sync); }
    public static void sync(ServerPlayer player) {
        if (!player.connection.hasChannel(QuestPackets.Catalog.TYPE)) return;
        var states = new HashMap<String, AncientQuest>(); var store = data(player.serverLevel());
        QuestDefinitions.all.forEach((id, q) -> { store.reconcile(player.getUUID(), q); states.put(id, store.get(player.getUUID(), id)); });
        SEARCHES.remove(player.getUUID()); PacketDistributor.sendToPlayer(player, new QuestPackets.Catalog(QuestDefinitions.all, states));
    }
    private static void send(ServerPlayer player, String id, AncientQuest state, int notice) {
        if (player.connection.hasChannel(QuestPackets.State.TYPE)) PacketDistributor.sendToPlayer(player, new QuestPackets.State(id, state, notice));
    }
    public static boolean unlocked(ServerPlayer player, QuestDefinition quest) {
        var store = data(player.serverLevel()); return quest.requires().stream().allMatch(id -> store.get(player.getUUID(), id).stage() == AncientQuest.COMPLETE);
    }
    public static ServerLevel level(ServerPlayer player, QuestDefinition quest) {
        return player.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(quest.goal().dimension())));
    }
    public static void handle(ServerPlayer player, QuestPackets.Request packet) {
        if (!player.connection.hasChannel(QuestPackets.Catalog.TYPE)) return;
        UUID id = player.getUUID(); int now = player.server.getTickCount();
        if (packet.id().isEmpty()) {
            if (now - SYNCS.getOrDefault(id, -40) >= 40) { SYNCS.put(id, now); sync(player); } return;
        }
        var q = QuestDefinitions.all.get(packet.id()); if (q == null || !q.playable()) return;
        var store = data(player.serverLevel()); store.reconcile(id, q); var state = store.get(id, q.id());
        if (!packet.accept() || !unlocked(player, q) || state.stage() == AncientQuest.COMPLETE) { send(player, q.id(), state, 0); return; }
        if (state.stage() == AncientQuest.ACTIVE) {
            if (q.goal().submission()) QuestTasks.submit(player, q, state);
            else send(player, q.id(), state, 0);
            return;
        }
        if (SEARCHES.containsKey(id)) { send(player, q.id(), state, 0); return; }
        if (!q.goal().type().equals("structure")) {
            var next = new AncientQuest(AncientQuest.ACTIVE, q.goal().x(), q.goal().y(), q.goal().z(), 0);
            store.put(id, q, next); send(player, q.id(), next, 1); return;
        }
        if (now - REQUESTS.getOrDefault(id, -600) < 600) { send(player, q.id(), state, 0); return; }
        var level = level(player, q); if (level == null) { send(player, q.id(), new AncientQuest(AncientQuest.NOT_FOUND, 0, 0, 0, 0), 0); return; }
        REQUESTS.put(id, now);
        SEARCHES.put(id, new Search(q.id(), q, player.serverLevel() == level ? player.blockPosition() : level.getSharedSpawnPos(), now + 3));
        send(player, q.id(), new AncientQuest(AncientQuest.SEARCHING, 0, 0, 0, 0), 0);
    }
    public static AncientQuest locate(ServerLevel level, BlockPos origin) { return locate(level, origin, QuestDefinitions.all.get(QuestDefinition.ANCIENT)); }
    private static AncientQuest locate(ServerLevel level, BlockPos origin, QuestDefinition q) {
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, ResourceLocation.parse(q.goal().structure())));
        if (level.structureManager().shouldGenerateStructures()) {
            var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), origin, q.goal().radius(), false);
            if (found != null) {
                var pos = found.getFirst(); var chunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS);
                var start = chunk.getStartForStructure(structure.value());
                if (start != null && start.isValid() && !start.getPieces().isEmpty()) {
                    var target = start.getPieces().getFirst().getBoundingBox().getCenter();
                    return new AncientQuest(AncientQuest.ACTIVE, target.getX(), target.getY(), target.getZ(), start.getChunkPos().toLong());
                }
            }
        }
        return new AncientQuest(AncientQuest.NOT_FOUND, 0, 0, 0, 0);
    }
    public static void progress(ServerPlayer player, QuestDefinition q, AncientQuest state, int amount) {
        if (state.stage() != AncientQuest.ACTIVE || !data(player.serverLevel()).get(player.getUUID(), q.id()).equals(state)) return;
        amount = Math.clamp(amount, 0, q.goal().count());
        if (amount == state.progress() && amount < q.goal().count()) return;
        var next = state.progress(amount); boolean done = amount == q.goal().count();
        if (done) next = next.complete(); data(player.serverLevel()).put(player.getUUID(), q, next);
        if (done) {
            for (var reward : q.rewards()) {
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(reward.item())); int left = reward.count();
                while (left > 0) { var stack = new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())); left -= stack.getCount(); if (!player.getInventory().add(stack)) player.drop(stack, false); }
            }
            player.giveExperiencePoints(q.experience());
        }
        send(player, q.id(), next, done ? 2 : 0);
    }
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.connection.hasChannel(QuestPackets.Catalog.TYPE)) return;
        UUID id = player.getUUID(); var search = SEARCHES.get(id);
        if (search != null && player.server.getTickCount() >= search.due()) {
            SEARCHES.remove(id); var q = QuestDefinitions.all.get(search.id()); if (q == null || !q.goal().equals(search.definition().goal())) return;
            AncientQuest next;
            try { next = locate(level(player, q), search.origin(), q); }
            catch (RuntimeException error) {
                org.slf4j.LoggerFactory.getLogger(TravelerAtlas.ID).warn("Quest lookup failed: {}", q.id(), error);
                next = new AncientQuest(AncientQuest.NOT_FOUND, 0, 0, 0, 0);
            }
            data(player.serverLevel()).put(id, q, next); send(player, q.id(), next, next.stage() == AncientQuest.ACTIVE ? 1 : 0);
        }
        if (player.tickCount % 20 == 0) for (var q : QuestDefinitions.all.values()) {
            var state = data(player.serverLevel()).get(id, q.id());
            if (state.stage() == AncientQuest.ACTIVE && unlocked(player, q)) QuestTasks.detect(player, q, state);
        }
    }
}
