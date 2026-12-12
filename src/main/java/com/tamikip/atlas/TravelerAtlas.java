package com.tamikip.atlas;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.function.Consumer;

@Mod(TravelerAtlas.ID)
public final class TravelerAtlas {
    public static final String ID = "traveler_atlas";
    public static Consumer<DiscoveryPayload> receiver = packet -> {};
    public static Consumer<RealmLayoutPayload> realmReceiver = packet -> {};
    public static Consumer<AnchorPackets.Snapshot> anchorReceiver = packet -> {};
    public static Consumer<AnchorPackets.Result> teleportReceiver = packet -> {};
    public static Consumer<QuestPackets.State> questReceiver = packet -> {};
    public static Consumer<QuestPackets.Catalog> questCatalogReceiver = packet -> {};
    public TravelerAtlas(IEventBus bus, net.neoforged.fml.ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, AtlasConfig.SPEC);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, AtlasConfig.SERVER_SPEC);
        bus.addListener(this::payloads);
        NeoForge.EVENT_BUS.addListener(StructureDiscovery::tick);
        NeoForge.EVENT_BUS.addListener(StructureDiscovery::logout);
        NeoForge.EVENT_BUS.addListener(AnchorService::logout);
        NeoForge.EVENT_BUS.addListener(QuestService::tick);
        NeoForge.EVENT_BUS.addListener(QuestService::logout);
        NeoForge.EVENT_BUS.addListener(QuestDefinitions::register);
        NeoForge.EVENT_BUS.addListener(QuestDefinitions::starting);
        NeoForge.EVENT_BUS.addListener(QuestCommands::register);
        NeoForge.EVENT_BUS.addListener(QuestService::datapackSync);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, QuestTasks::killed);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, QuestTasks::broken);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, QuestTasks::interacted);
    }
    private void payloads(RegisterPayloadHandlersEvent event) {
        var anchors = event.registrar("1").optional();
        anchors.playToServer(QuestPackets.Request.TYPE, QuestPackets.Request.CODEC,
            (packet, context) -> QuestService.handle((net.minecraft.server.level.ServerPlayer) context.player(), packet));
        anchors.playToClient(QuestPackets.State.TYPE, QuestPackets.State.CODEC, (packet, context) -> questReceiver.accept(packet));
        anchors.playToClient(QuestPackets.Catalog.TYPE, QuestPackets.Catalog.CODEC, (packet, context) -> questCatalogReceiver.accept(packet));
        anchors.playToServer(AnchorPackets.Request.TYPE, AnchorPackets.Request.CODEC,
            (packet, context) -> AnchorService.handle((net.minecraft.server.level.ServerPlayer) context.player(), packet));
        anchors.playToClient(AnchorPackets.Snapshot.TYPE, AnchorPackets.Snapshot.CODEC, (packet, context) -> anchorReceiver.accept(packet));
        anchors.playToClient(AnchorPackets.Result.TYPE, AnchorPackets.Result.CODEC, (packet, context) -> teleportReceiver.accept(packet));
        event.registrar("1").optional().playToClient(DiscoveryPayload.TYPE, DiscoveryPayload.CODEC,
            (packet, context) -> receiver.accept(packet));
        event.registrar("1").optional().playToClient(RealmLayoutPayload.TYPE, RealmLayoutPayload.CODEC,
            (packet, context) -> realmReceiver.accept(packet));
    }
}
