package com.tamikip.atlasverify;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.nio.file.*;

@Mod("atlas_server_check")
public final class ServerVerification {
    public ServerVerification() { NeoForge.EVENT_BUS.addListener(this::started); }
    private void started(ServerStartedEvent event) {
        try { NewWorldRegistryTest.run(event.getServer()); }
        catch (Exception e) { throw new RuntimeException(e); }
        var missing = com.tamikip.atlas.QuestService.locate(event.getServer().overworld(), net.minecraft.core.BlockPos.ZERO);
        if (missing.stage() != com.tamikip.atlas.data.AncientQuest.NOT_FOUND) throw new AssertionError("Flat world must report no ancient city");
        try { Files.writeString(Path.of("../../output/server-validation.json"), "{\"status\":\"passed\",\"dedicated_server_startup\":true}"); }
        catch (Exception e) { throw new RuntimeException(e); }
        event.getServer().halt(false);
    }
}
