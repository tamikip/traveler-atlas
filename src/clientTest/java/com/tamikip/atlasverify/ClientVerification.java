package com.tamikip.atlasverify;

import com.tamikip.atlas.client.*;
import com.tamikip.atlas.data.AtlasData;
import com.tamikip.atlas.data.SurfaceData;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import java.nio.file.*;
import java.util.Set;

@Mod(value = "atlas_client_check", dist = Dist.CLIENT)
public final class ClientVerification {
    private int ticks;
    private boolean hidden;
    private String capture;
    private volatile BlockPos origin;
    private AtlasData before;
    private int markerCount;
    private int closeUpTick;
    private boolean hoverTesting;
    private int hoverX, hoverY;
    private String expectedBiome;
    private volatile BlockPos starlightOrigin;
    private int starlightTicks;
    private int starlightCompleteTick;
    private int uiX, uiZ, uiCount, uiTicks;
    private long uiWaypoint;
    private volatile BlockPos[] netherOrigins;
    private int netherTicks;
    private int adaptationTicks, reloadAt, remoteOriginal;
    private boolean reloading, reloaded;
    private boolean realmsTesting;
    private volatile BlockPos realmBorder;
    private int realmTicks;
    private TeleportVerification teleports;
    private String leftPlate, rightPlate;
    private static final net.minecraft.resources.ResourceKey<Level> REALMS = net.minecraft.resources.ResourceKey.create(
        Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("atlas_client_check", "realms"));
    private static final net.minecraft.resources.ResourceKey<Level> HIGH_CEILING = net.minecraft.resources.ResourceKey.create(
        Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("atlas_client_check", "high_ceiling"));
    private static final net.minecraft.resources.ResourceKey<Level> STARLIGHT = net.minecraft.resources.ResourceKey.create(
        Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("eternal_starlight", "starlight"));
    private static int checks;
    private static final Path OUT = Path.of("../../output");
    private static final int[][] ROUTE = {{-96,-96},{0,-160},{120,-120},{180,0},{96,128},{-48,160},{-160,64},{24,32}};
    public ClientVerification(net.neoforged.bus.api.IEventBus bus) {
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) -> event.registerItem(
            net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.ITEM, (stack, context) -> new net.neoforged.neoforge.energy.IEnergyStorage() {
                public int getEnergyStored() { return stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getInt("verify_energy"); }
                public int getMaxEnergyStored() { return 12000; }
                public boolean canExtract() { return true; }
                public boolean canReceive() { return false; }
                public int receiveEnergy(int max, boolean simulate) { return 0; }
                public int extractEnergy(int max, boolean simulate) {
                    int amount = Math.min(max, getEnergyStored());
                    if (!simulate) net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("verify_energy", getEnergyStored() - amount));
                    return amount;
                }
            }, net.minecraft.world.item.Items.REDSTONE));
        if (Boolean.getBoolean("atlas.verify.arrivals")) { new ArrivalVerification(); return; }
        if (Boolean.getBoolean("atlas.verify.cache")) { new CacheVerification(); return; }
        if (Boolean.getBoolean("atlas.verify.quests")) { new QuestVerification(); return; }
        if (Boolean.getBoolean("atlas.verify.icons")) { new IconVerification(); return; }
        NeoForge.EVENT_BUS.addListener(this::tick); NeoForge.EVENT_BUS.addListener(this::frame);
        NeoForge.EVENT_BUS.addListener(this::screenFrame);
    }
    private static void check(boolean pass, String name) { if (!pass) throw new AssertionError(name); checks++; System.out.println("ATLAS_CLIENT_PASS " + name); }
    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance(); mc.options.pauseOnLostFocus = false;
        if (mc.player == null || mc.level == null) return;
        if (capture != null) return;
        ticks++;
        if (teleports != null) { teleports.tick(); return; }
        if (realmsTesting) { verifyRealms(); return; }
        if (ticks == 40) mc.getSingleplayerServer().execute(() -> {
            var server = mc.getSingleplayerServer(); var level = server.overworld();
            var village = level.findNearestMapStructure(TagKey.create(Registries.STRUCTURE, ResourceLocation.withDefaultNamespace("village")), BlockPos.ZERO, 32, false);
            if (village == null) throw new AssertionError("No village in verification world");
            origin = village;
            System.out.println("ATLAS_TEST_VILLAGE " + village);
            var chunk = level.getChunk(village.getX() >> 4, village.getZ() >> 4);
            chunk.getAllStarts().forEach((s, start) -> {
                var key = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(s);
                if (start.isValid() && key != null && key.getPath().startsWith("village")) origin = start.getBoundingBox().getCenter();
            });
            teleport(0, 0);
        });
        if (origin == null) { if (ticks > 1200) throw new AssertionError("Village locate timeout"); return; }
        if (ticks >= 120 && ticks < 840 && (ticks - 120) % 90 == 0) {
            int[] next = ROUTE[(ticks - 120) / 90]; mc.getSingleplayerServer().execute(() -> teleport(next[0], next[1]));
        }
        if (ticks == 855) KeyMapping.click(AtlasClient.OPEN.getKey());
        if (ticks == 880) {
            check(mc.screen instanceof AtlasScreen, "M opens atlas");
            check(java.util.Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().equals("gui.xaero_open_map"))
                .allMatch(k -> k.matches(org.lwjgl.glfw.GLFW.GLFW_KEY_N, 0)), "Xaero conflict migrated to N");
            check(AtlasClient.structureSupport(), "integrated server negotiated discovery");
            check(AtlasClient.data().regionCount() > 3, "terrain exploration populated multiple regions");
            check(AtlasClient.data().cell(mc.player.getBlockX(), mc.player.getBlockZ()).height() > 40, "sampled surface height is valid");
            markerCount = AtlasClient.data().markers().size();
            check(AtlasClient.data().markers().stream().anyMatch(m -> m.id().contains("village")), "real generated village discovered");
            var map = (AtlasScreen) mc.screen; map.view.scale = 1.35;
            map.view.x = origin.getX() + 20; map.view.z = origin.getZ() + 40;
        }
        if (ticks == 915) capture = "atlas-in-game.png";
        if (ticks == 925) {
            var map = (AtlasScreen) mc.screen;
            double x = map.view.worldX(300, map.width), z = map.view.worldZ(200, map.height);
            map.mouseScrolled(300, 200, 0, 2);
            check(Math.abs(map.view.worldX(300, map.width) - x) < .0001 && Math.abs(map.view.worldZ(200, map.height) - z) < .0001, "native screen zoom anchor");
            double center = map.view.x;
            map.mouseClicked(80, 180, 0); map.mouseDragged(100, 180, 0, 20, 0); map.mouseReleased(100, 180, 0);
            check(map.view.x != center, "native screen drag pans");
            map.recenter(); check(Math.abs(map.view.x - mc.player.getX()) < .01, "recenter");
            map.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_M, 0, 0); check(mc.screen == null, "M closes atlas");
            before = AtlasClient.data(); before.flush().join();
            mc.getSingleplayerServer().execute(() -> {
                var server = mc.getSingleplayerServer(); var p = server.getPlayerList().getPlayers().getFirst();
                prepareNetherFixtures(server.getLevel(Level.NETHER));
                p.teleportTo(server.getLevel(Level.NETHER), 0, 80, 0, Set.of(), 0, 0);
            });
        }
        if (ticks == 1000) {
            check(mc.level.dimension() == Level.NETHER, "entered nether");
            check(AtlasClient.data() != before, "dimension cache isolated");
            check(AtlasClient.data().markers().stream().noneMatch(m -> m.id().contains("village")), "overworld marker hidden in nether");
            verifyNetherSamples();
            mc.getSingleplayerServer().execute(() -> teleport(0, 0));
        }
        if (ticks == 1090) {
            check(mc.level.dimension() == Level.OVERWORLD, "returned to overworld");
            check(AtlasClient.data().markers().size() >= markerCount, "discovered landmarks restored after dimension switch");
            KeyMapping.click(AtlasClient.OPEN.getKey());
        }
        if (ticks == 1120) capture = "atlas-return.png";
        if (ticks == 1140) {
            var map = (AtlasScreen) mc.screen;
            map.view.scale = 4; map.view.x = origin.getX(); map.view.z = origin.getZ();
            var details = AtlasClient.data().surfaces().snapshot(origin.getX() - 100, origin.getZ() - 100, 200, 200);
            int roofs = 0, paths = 0, trees = 0;
            for (int z = origin.getZ() - 100; z < origin.getZ() + 100; z++) for (int x = origin.getX() - 100; x < origin.getX() + 100; x++) {
                int kind = details.kind(x, z);
                if (kind == SurfaceData.ROOF) roofs++;
                if (kind == SurfaceData.PATH) paths++;
                if (kind == SurfaceData.LEAVES) trees++;
            }
            check(roofs > 30, "real village roofs recorded per block: " + roofs);
            check(paths > 30, "real village paths recorded per block: " + paths);
            check(trees > 30, "real tree canopies recorded per block: " + trees);
        }
        if (ticks >= 1190 && closeUpTick == 0 && ((AtlasScreen) mc.screen).readyDetailDensity() >= 8) {
            check(true, "maximum zoom renders at eight physical pixels per block");
            capture = "atlas-close-up.png"; closeUpTick = ticks;
        }
        if (ticks > 1490 && closeUpTick == 0) throw new AssertionError("High-resolution tiles did not finish");
        if (closeUpTick > 0 && ticks == closeUpTick + 10) {
            var map = (AtlasScreen) mc.screen;
            map.view.scale = 1.35; map.view.x = origin.getX() + 20; map.view.z = origin.getZ() + 40;
            hoverTesting = true; selectHoverPoint(map, "minecraft:plains", null);
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 90) {
            var map = (AtlasScreen) mc.screen;
            check(expectedBiome.equals(map.hoveredBiome()), "hover card follows the displayed biome");
            check(map.biomeLift() > 3.9, "connected biome animates to raised position");
            capture = "atlas-biome-hover.png";
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 100) { hoverX = 10; hoverY = 20; }
        if (closeUpTick > 0 && ticks == closeUpTick + 120) {
            var map = (AtlasScreen) mc.screen;
            check(map.hoveredBiome() == null && map.biomeLift() < .01, "leaving map dismisses card and lowers region");
            capture = "atlas-hover-rest.png"; map.mouseClicked(map.width - 52, 75, 0);
            hoverX = map.width - 80; hoverY = 180;
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 130) {
            var map = (AtlasScreen) mc.screen;
            check(map.hoveredBiome() == null, "journal blocks biome hover");
            map.mouseClicked(map.width - 52, 75, 0);
            selectHoverPoint(map, null, expectedBiome);
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 131) { hoverX = 10; hoverY = 20; }
        if (closeUpTick > 0 && ticks == closeUpTick + 132) selectHoverPoint((AtlasScreen) mc.screen, expectedBiome, null);
        if (closeUpTick > 0 && ticks == closeUpTick + 180) {
            var map = (AtlasScreen) mc.screen;
            check(expectedBiome.equals(map.hoveredBiome()) && map.biomeLift() > 3.9, "rapid hover exit and switching biome replaces the raised region");
            map.mouseClicked(hoverX, hoverY, 0);
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 190) {
            var map = (AtlasScreen) mc.screen;
            check(map.hoveredBiome() == null, "dragging suppresses biome card");
            map.mouseReleased(hoverX, hoverY, 0); map.view.x += 100000;
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 210) {
            var map = (AtlasScreen) mc.screen;
            check(map.hoveredBiome() == null && map.biomeLift() < .01, "unexplored fog does not show a biome card");
            mc.setScreen(null); hoverX = 10; hoverY = 20;
            mc.getSingleplayerServer().execute(() -> {
                var level = mc.getSingleplayerServer().getLevel(Level.END);
                level.getChunk(10, 0);
                level.setBlock(new BlockPos(146, 0, 2), net.minecraft.world.level.block.Blocks.END_STONE.defaultBlockState(), 3);
                teleportEnd(0, 0);
            });
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 205) capture = "atlas-fog-unexplored.png";
        if (closeUpTick > 0 && ticks >= closeUpTick + 290 && ticks <= closeUpTick + 610 && (ticks - closeUpTick - 290) % 80 == 0) {
            int[][] route = {{-80,-80},{80,-80},{80,80},{-80,80},{0,0}};
            int[] next = route[(ticks - closeUpTick - 290) / 80];
            mc.getSingleplayerServer().execute(() -> teleportEnd(next[0], next[1]));
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 650)
            mc.getSingleplayerServer().execute(() -> teleportEnd(146, 0));
        if (closeUpTick > 0 && ticks == closeUpTick + 700) {
            check(mc.level.dimension() == Level.END, "entered real End island");
            var details = AtlasClient.data().surfaces().snapshot(-190, -190, 380, 380);
            int air = 0, stone = 0, pillars = 0, structures = 0;
            for (int z = -190; z < 190; z++) for (int x = -190; x < 190; x++) {
                int kind = details.kind(x, z);
                if (kind == SurfaceData.VOID) air++;
                if (kind == SurfaceData.END_STONE) stone++;
                if (kind == SurfaceData.OBSIDIAN) pillars++;
                if (kind == SurfaceData.STONEWORK) structures++;
            }
            check(air > 20000, "real explored End void classified: " + air);
            check(stone > 10000, "real island end stone classified: " + stone);
            check(pillars > 100 && structures > 5, "real obsidian pillars and stone structures classified: " + pillars + "/" + structures);
            check(details.kind(146, 2) == SurfaceData.END_STONE && details.top(146, 2) == 0 && !AtlasClient.data().cell(146, 2).isVoid(),
                "solid end stone at minimum build height survives sampling");
            check(AtlasClient.data().cell(-142, 2).isVoid(), "air outside island is not recorded as land");
            mc.getSingleplayerServer().execute(() -> teleportEnd(0, 0));
            KeyMapping.click(AtlasClient.OPEN.getKey());
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 730) {
            var map = (AtlasScreen) mc.screen;
            map.view.scale = 1.6; map.view.x = 0; map.view.z = 0;
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 800) capture = "atlas-end-fixed.png";
        if (closeUpTick > 0 && ticks == closeUpTick + 805) {
            var map = (AtlasScreen) mc.screen;
            hoverX = (int) map.view.screenX(-142, map.width); hoverY = (int) map.view.screenZ(2, map.height);
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 835) {
            var map = (AtlasScreen) mc.screen;
            check(map.hoveredBiome() == null && map.biomeLift() < .01, "real End void cannot raise a biome or show a biome card");
            selectHoverPoint(map, "minecraft:the_end", null);
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 905) {
            var map = (AtlasScreen) mc.screen;
            check("minecraft:the_end".equals(map.hoveredBiome()) && map.biomeLift() > 3.9, "End island retains biome card and raised hover");
            capture = "atlas-end-hover.png";
        }
        if (closeUpTick > 0 && ticks == closeUpTick + 920) {
            mc.setScreen(null); hoverX = 10; hoverY = 20;
            mc.getSingleplayerServer().execute(() -> {
                var level = mc.getSingleplayerServer().getLevel(STARLIGHT);
                if (level == null) throw new AssertionError("Eternal Starlight test dependency not loaded");
                var found = level.findClosestBiome3d(b -> b.unwrapKey().map(k -> k.location().getPath().equals("starlight_forest")).orElse(false),
                    new BlockPos(0, 80, 0), 4096, 64, 32);
                if (found == null) throw new AssertionError("Could not locate generated Starlight forest");
                starlightOrigin = found.getFirst(); teleportStarlight(0, 0);
            });
        }
        if (starlightOrigin != null && mc.level.dimension().equals(STARLIGHT)) verifyStarlight();
        if (starlightCompleteTick != 0) verifyUi(++uiTicks);
        if (netherOrigins != null && mc.level.dimension() == Level.NETHER) verifyNetherViews();
        if (mc.level.dimension() == HIGH_CEILING) verifyAdaptation();
    }
    private void verifyStarlight() {
        var mc = Minecraft.getInstance(); starlightTicks++;
        if (starlightTicks == 30) {
            check(true, "entered a third-party dimension without a production adapter");
            var position = mc.player.blockPosition();
            var blue = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("eternal_starlight", "cyan_lunar_leaves")).defaultBlockState();
            var violet = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("eternal_starlight", "purple_lunar_leaves")).defaultBlockState();
            int cyan = SurfaceSampler.block(blue, mc.level, position), purple = SurfaceSampler.block(violet, mc.level, position);
            check((cyan & 255) > (cyan >> 16 & 255) && (cyan >> 8 & 255) > (cyan >> 16 & 255), "model sprites preserve actual cyan foliage");
            check((purple & 255) > (purple >> 8 & 255), "same biome can contain independently purple foliage");
            check(cyan != blue.getMapColor(mc.level, position).col, "texture-derived color does not use coarse block MapColor");
            SurfaceSampler.clear();
            check(cyan == SurfaceSampler.block(blue, mc.level, position), "sprite cache rebuild is deterministic");
            var biome = mc.level.getBiome(position).value();
            int expected = biome.getGrassColor(0, 0) & 0xFFFFFF;
            int actual = MapPalette.color("unregistered_mod:forest", biome);
            check(actual == expected, "unseen forest names use biome effects instead of green presets: " + Integer.toHexString(actual) + "/" + Integer.toHexString(expected));
        }
        if (starlightTicks >= 80 && starlightTicks <= 320 && (starlightTicks - 80) % 80 == 0) {
            int[][] route = {{-70,-70},{70,-70},{70,70},{0,0}};
            int[] next = route[(starlightTicks - 80) / 80];
            mc.getSingleplayerServer().execute(() -> teleportStarlight(next[0], next[1]));
        }
        if (starlightTicks == 410) {
            var data = AtlasClient.data();
            var snapshot = data.surfaces().snapshot(starlightOrigin.getX() - 150, starlightOrigin.getZ() - 150, 300, 300);
            int sampled = 0, coloredLeaves = 0;
            for (int z = starlightOrigin.getZ() - 150; z < starlightOrigin.getZ() + 150; z++)
                for (int x = starlightOrigin.getX() - 150; x < starlightOrigin.getX() + 150; x++) {
                    int packed = snapshot.packed(x, z);
                    if (SurfaceData.sampled(packed)) sampled++;
                    if (snapshot.kind(x, z) == SurfaceData.LEAVES && (packed & 255) > (packed >> 16 & 255)) coloredLeaves++;
                }
            check(sampled > 20000, "generated third-party terrain uses sampled source colors: " + sampled);
            check(coloredLeaves > 1000, "actual generated blue-purple tree cover recorded: " + coloredLeaves);
            check((data.cell(mc.player.getBlockX(), mc.player.getBlockZ()).color() & com.tamikip.atlas.data.Cartography.SAMPLED_FLAG) != 0,
                "custom biome palette persisted with source-color metadata");
            KeyMapping.click(AtlasClient.OPEN.getKey());
        }
        if (starlightTicks == 435) {
            var map = (AtlasScreen) mc.screen;
            map.view.scale = 1.55; map.view.x = starlightOrigin.getX(); map.view.z = starlightOrigin.getZ();
        }
        if (starlightTicks == 510) capture = "atlas-starlight-fixed.png";
        if (starlightTicks == 520) {
            selectHoverPoint((AtlasScreen) mc.screen, "eternal_starlight:starlight_forest", null);
        }
        if (starlightTicks >= 585 && starlightCompleteTick == 0) {
            var map = (AtlasScreen) mc.screen;
            boolean ready = "eternal_starlight:starlight_forest".equals(map.hoveredBiome()) && map.biomeLift() > 3.9;
            if (ready) {
                check(true, "modded biome preserves translated hover card and raised region");
                capture = "atlas-starlight-hover.png"; starlightCompleteTick = starlightTicks;
            } else if (starlightTicks % 40 == 25) {
                System.out.println("ATLAS_HOVER_WAIT " + starlightTicks + " point=" + hoverX + "," + hoverY
                    + " biome=" + map.hoveredBiome() + " lift=" + map.biomeLift() + " revision=" + AtlasClient.data().revision());
                capture = "atlas-starlight-hover-pending.png";
            }
            if (starlightTicks > 800) throw new AssertionError("Modded biome hover timeout: " + map.hoveredBiome() + " lift=" + map.biomeLift());
        }
    }
    private void verifyUi(int step) {
        var mc = Minecraft.getInstance();
        if (step == 15) {
            var map = (AtlasScreen) mc.screen;
            check(!map.journalOpen(), "journal defaults to collapsed");
            check(map.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .noneMatch(w -> w.getMessage().getString().contains("群系边界") || w.getMessage().getString().contains("结构标记")), "old layer controls removed");
            hoverX = 10; hoverY = 20;
            uiCount = AtlasClient.waypoints().points().size();
            uiX = (int) Math.floor(map.view.worldX(map.width / 2 + 45, map.width));
            uiZ = (int) Math.floor(map.view.worldZ(map.height / 2 - 30, map.height));
            map.mouseClicked(map.width / 2 + 45, map.height / 2 - 30, 1);
            check(mc.screen == map && map.contextOpen() && AtlasClient.waypoints().points().size() == uiCount, "right-click opens menu without creating a waypoint");
            map.mouseClicked(map.width / 2 + 65, map.height / 2 + 7, 0);
            check(mc.screen instanceof WaypointScreen, "context menu opens waypoint editor on selection");
            check(map.readyDetailDensity() > 0, "waypoint dialog retains map textures without blanking terrain");
            editBox().setValue("家 R M"); capture = "atlas-ui-waypoint.png";
        }
        if (step == 20) mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
        if (step == 25) {
            check(mc.screen instanceof AtlasScreen && AtlasClient.waypoints().points().size() == uiCount + 1, "waypoint save returns to map and persists");
            var saved = AtlasClient.waypoints().points().stream().filter(p -> p.name().equals("家 R M")).findFirst().orElseThrow();
            uiWaypoint = saved.id(); check(saved.x() == uiX && saved.z() == uiZ, "waypoint uses clicked world coordinates");
            var map = (AtlasScreen) mc.screen; map.mouseClicked(70, 80, 0); editBox().setValue("家 R M");
            double center = map.view.x;
            map.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_M, 0, 0); map.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_R, 0, 0);
            check(mc.screen == map && map.view.x == center && editBox().isFocused(), "typing M and R preserves search focus and map position");
        }
        if (step == 35) {
            var map = (AtlasScreen) mc.screen;
            check(map.searchResultCount() == 1, "named waypoint appears in search"); capture = "atlas-ui-search.png";
        }
        if (step == 40) {
            var map = (AtlasScreen) mc.screen; map.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
            check(map.view.x == uiX && map.view.z == uiZ, "Enter navigates to search result");
            hoverX = map.width / 2; hoverY = map.height / 2;
        }
        if (step == 55) {
            var map = (AtlasScreen) mc.screen; map.mouseClicked(hoverX, hoverY, 1);
            check(mc.screen == map && map.contextOpen(), "existing waypoint uses context menu");
            map.mouseClicked(hoverX + 20, hoverY + 37, 0);
            check(mc.screen instanceof WaypointScreen, "edit option opens existing waypoint");
            editBox().setValue("家"); mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
            check(AtlasClient.waypoints().points().stream().anyMatch(p -> p.id() == uiWaypoint && p.name().equals("家")), "editing preserves waypoint identity");
            hoverX = 10; hoverY = 20;
        }
        if (step == 60) {
            var map = (AtlasScreen) mc.screen; map.mouseClicked(70, 80, 0); editBox().setValue("starlight_forest");
        }
        if (step == 85) {
            var map = (AtlasScreen) mc.screen;
            check(map.searchResultCount() > 0, "explored modded biome searchable by registry id");
            map.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
            check(mc.screen == map && !editBox().isFocused(), "first Escape dismisses search without closing map");
            editBox().setValue(""); map.mouseClicked(map.width - 52, 75, 0);
            check(map.journalOpen(), "journal button opens discovered place list");
        }
        if (step == 95) capture = "atlas-ui-journal.png";
        if (step == 97) {
            var map = (AtlasScreen) mc.screen; map.mouseClicked(map.width - 52, 75, 0);
            map.mouseClicked(map.width - 2, map.height - 60, 1);
            check(map.contextOpen(), "menu opens near bottom right edge");
            map.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
            check(mc.screen == map && !map.contextOpen(), "Escape dismisses menu without closing map");
            map.mouseClicked(map.width - 2, map.height - 60, 1); capture = "atlas-ui-context.png";
        }
        if (step == 98) {
            var map = (AtlasScreen) mc.screen;
            map.mouseClicked(map.width - 30, map.height - 26, 0);
            check(mc.screen instanceof WaypointScreen, "edge menu stays visible and selectable");
            mc.screen.onClose(); map.mouseClicked(map.width - 52, 75, 0);
        }
        if (step == 100) {
            var map = (AtlasScreen) mc.screen; map.mouseClicked(map.width - 52, 75, 0);
            double scale = map.view.scale;
            map.mouseClicked(31, 215, 0); map.mouseReleased(31, 215, 0);
            check(map.view.scale != scale, "zoom track changes map scale");
            map.view.scale = 1.55; map.recenter();
            mc.options.guiScale().set(4); mc.resizeDisplay();
        }
        if (step == 125) {
            var map = (AtlasScreen) mc.screen;
            check(map.width == 400 && map.height == 250 && map.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).allMatch(w -> w.getX() >= 0 && w.getY() >= 0 && w.getRight() <= map.width && w.getBottom() <= map.height), "all controls fit compact GUI scale");
            capture = "atlas-ui-compact.png";
        }
        if (step == 130) { mc.options.guiScale().set(2); mc.resizeDisplay(); }
        if (step == 150) capture = "atlas-ui-starlight.png";
        if (step == 165) { mc.setScreen(null); mc.getSingleplayerServer().execute(() -> teleport(0, 0)); }
        if (step == 205) {
            check(AtlasClient.waypoints().points().stream().noneMatch(p -> p.name().equals("家")), "waypoint UI data isolated on dimension switch");
            AtlasClient.waypoints().put(0, "家", origin.getX() - 95, origin.getZ() - 75);
            KeyMapping.click(AtlasClient.OPEN.getKey());
        }
        if (step == 220) {
            var map = (AtlasScreen) mc.screen; map.view.x = origin.getX() + 20; map.view.z = origin.getZ() + 40; map.view.scale = 1.35;
        }
        if (step == 250) capture = "atlas-ui-overworld.png";
        if (step == 265) {
            mc.setScreen(null);
            mc.getSingleplayerServer().execute(() -> {
                var level = mc.getSingleplayerServer().getLevel(Level.NETHER);
                var positions = new BlockPos[2]; String[] biomes = {"crimson_forest", "warped_forest"};
                for (int i = 0; i < 2; i++) {
                    String name = biomes[i];
                    var found = level.findClosestBiome3d(b -> b.unwrapKey().map(k -> k.location().getPath().equals(name)).orElse(false),
                        new BlockPos(-600, 70, -300), 2048, 32, 16);
                    if (found == null) throw new AssertionError("Missing Nether test biome: " + name);
                    positions[i] = found.getFirst();
                }
                netherOrigins = positions; teleportNether(0, 0, 0);
            });
        }
    }
    private static net.minecraft.world.level.block.Block[] netherBlocks() {
        return new net.minecraft.world.level.block.Block[]{net.minecraft.world.level.block.Blocks.NETHER_WART_BLOCK,
            net.minecraft.world.level.block.Blocks.WARPED_WART_BLOCK, net.minecraft.world.level.block.Blocks.BASALT,
            net.minecraft.world.level.block.Blocks.SOUL_SOIL, net.minecraft.world.level.block.Blocks.NETHERRACK,
            net.minecraft.world.level.block.Blocks.LAVA};
    }
    private static void prepareNetherFixtures(net.minecraft.server.level.ServerLevel level) {
        var blocks = netherBlocks();
        for (int i = 0; i < blocks.length; i++) {
            int x = 2 + 4 * i; level.getChunk(x >> 4, 0);
            for (int y = 61; y <= 127; y++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if (dx != 0 || dz != 0 || y >= 111)
                    level.setBlock(new BlockPos(x + dx, y, 2 + dz), net.minecraft.world.level.block.Blocks.BEDROCK.defaultBlockState(), 2);
            for (int y = 61; y <= 110; y++) level.setBlock(new BlockPos(x, y, 2), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x, 60, 2), (i < 2 ? net.minecraft.world.level.block.Blocks.NETHERRACK : blocks[i]).defaultBlockState(), 2);
            if (i < 2) {
                var stem = i == 0 ? net.minecraft.world.level.block.Blocks.CRIMSON_STEM : net.minecraft.world.level.block.Blocks.WARPED_STEM;
                for (int y = 61; y < 70; y++) level.setBlock(new BlockPos(x, y, 2), stem.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x, 70, 2), blocks[i].defaultBlockState(), 2);
            }
        }
    }
    private void verifyNetherSamples() {
        var mc = Minecraft.getInstance(); var data = AtlasClient.data(); var samples = data.surfaces().snapshot(0, 0, 28, 8);
        int red = samples.packed(2, 2), blue = samples.packed(6, 2);
        check(samples.kind(2, 2) == SurfaceData.LEAVES && samples.kind(6, 2) == SurfaceData.LEAVES,
            "crimson and warped wart blocks sampled as canopy");
        check(samples.top(2, 2) == 70 && samples.ground(2, 2) == 60 && samples.ground(6, 2) == 60,
            "fungal canopy height separated from cavern floor");
        check((red >> 16 & 255) > (red >> 8 & 255) * 2 && (blue >> 8 & 255) > (blue >> 16 & 255) * 2,
            "sampled Nether canopies retain red and cyan source hues");
        var blocks = netherBlocks();
        for (int i = 0; i < blocks.length; i++) {
            int x = 2 + i * 4, packed = samples.packed(x, 2);
            var pos = new BlockPos(x, i < 2 ? 70 : 60, 2); var state = blocks[i].defaultBlockState();
            int expected = i == 5 ? SurfaceSampler.fluid(state.getFluidState(), mc.level, pos) : SurfaceSampler.block(state, mc.level, pos);
            check(SurfaceData.sampled(packed) && (packed & 0xFFFFFF) == expected && (data.cell(x, 2).color() & 0xFFFFFF) == expected,
                "Nether detail and overview use actual texture color: " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(blocks[i]));
        }
        var biome = mc.level.getBiome(mc.player.blockPosition()).value();
        int crimson = MapPalette.color("minecraft:crimson_forest", biome), warped = MapPalette.color("minecraft:warped_forest", biome);
        check((crimson >> 16 & 255) > (crimson >> 8 & 255) + 30 && (warped >> 8 & 255) > (warped >> 16 & 255) + 30,
            "specific Nether biome fallback takes precedence over generic forest rule");
    }
    private void verifyNetherViews() {
        var mc = Minecraft.getInstance(); netherTicks++;
        int biome = netherTicks > 210 ? 1 : 0, local = biome == 0 ? netherTicks : netherTicks - 210;
        if (local >= 30 && local <= 120 && local % 30 == 0) {
            int[][] route = {{-48,-48},{48,-48},{48,48},{0,0}}; int[] offset = route[local / 30 - 1];
            mc.getSingleplayerServer().execute(() -> teleportNether(biome, offset[0], offset[1]));
        }
        if (local == 140) KeyMapping.click(AtlasClient.OPEN.getKey());
        if (local == 155) {
            var map = (AtlasScreen) mc.screen; map.view.scale = 1.8;
            map.view.x = netherOrigins[biome].getX(); map.view.z = netherOrigins[biome].getZ();
        }
        if (local == 195) {
            check(mc.screen instanceof AtlasScreen && ((AtlasScreen) mc.screen).readyDetailDensity() >= 1,
                "real Nether forest preview renders with source colors: " + biome);
            capture = biome == 0 ? "atlas-nether-crimson.png" : "atlas-nether-warped.png";
        }
        if (netherTicks == 210) { mc.setScreen(null); mc.getSingleplayerServer().execute(() -> teleportNether(1, 0, 0)); }
        if (netherTicks == 420) {
            mc.setScreen(null);
            mc.getSingleplayerServer().execute(() -> {
                var level = mc.getSingleplayerServer().getLevel(HIGH_CEILING);
                level.getChunk(0, 0);
                level.setBlock(new BlockPos(2, 180, 2), net.minecraft.world.level.block.Blocks.WARPED_WART_BLOCK.defaultBlockState(), 2);
                for (int y = 181; y < 296; y++) level.setBlock(new BlockPos(10, y, 2), net.minecraft.world.level.block.Blocks.NETHERRACK.defaultBlockState(), 2);
                var player = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                player.teleportTo(level, .5, 185, .5, Set.of(), 0, 0);
                player.getAbilities().flying = true; player.onUpdateAbilities();
            });
        }
    }
    private void verifyAdaptation() {
        var mc = Minecraft.getInstance(); adaptationTicks++;
        if (adaptationTicks == 120) {
            var data = AtlasClient.data(); var samples = data.surfaces().snapshot(0, 0, 16, 16);
            check(samples.top(2, 2) == 180 && samples.top(6, 2) == 180, "unregistered high-ceiling dimension maps its Y=180 floor below Y=303 roof");
            check(samples.kind(10, 2) == SurfaceData.CAVE_WALL && !data.cell(10, 2).isVoid(), "solid cavern pillars are recorded as walls instead of void holes");
            int grass = samples.packed(6, 2);
            check(SurfaceData.sampled(grass) && (grass >> 16 & 255) > (grass >> 8 & 255), "new biome tint is sampled without a named palette preset");
            var source = samples.source(2, 2);
            check(source != null && source.state().contains("warped_wart_block") && source.biome().equals("atlas_client_check:violet_grove"), "native sampling records material and biome identity");
            remoteOriginal = samples.packed(2, 2) & 0xFFFFFF;
            data.surfaces().put(8194, 8194, remoteOriginal, SurfaceData.LEAVES | SurfaceData.SAMPLED, 180, 180, source);
            data.put(8194, 8194, source.biome(), remoteOriginal | com.tamikip.atlas.data.Cartography.SAMPLED_FLAG, 180);
            check(mc.level.getChunkSource().getChunk(512, 512, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null,
                "remote material fixture has no loaded world chunk");
            var resolver = new StoredSurfaceColors(mc.level);
            var missing = new SurfaceData.Source("{Name:\"removed_mod:missing\"}", source.biome(), false);
            check(resolver.color(missing, 8194, 180, 8194, 0x123456) == 0x123456, "removed mod material keeps recorded color");
            int[] vertices = new int[32];
            float[] coords = {0,0,1,0,1,1,0,1};
            for (int i = 0; i < 4; i++) { vertices[i * 8] = Float.floatToIntBits(coords[i * 2]); vertices[i * 8 + 2] = Float.floatToIntBits(coords[i * 2 + 1]); }
            check(Math.abs(SurfaceSampler.projectedArea(vertices) - 1) < .0001, "top-face texture weighting measures projected geometry");
            data.flush().join(); KeyMapping.click(AtlasClient.OPEN.getKey());
        }
        if (adaptationTicks == 155) capture = "atlas-auto-adaptation.png";
        if (adaptationTicks == 175) {
            mc.setScreen(null); reloading = true;
            var packs = mc.getResourcePackRepository(); packs.reload();
            var selected = new java.util.ArrayList<>(packs.getSelectedIds()); selected.add("file/atlas-color-probe"); packs.setSelected(selected);
            mc.reloadResourcePacks().whenComplete((value, error) -> mc.execute(() -> {
                if (error != null) throw new RuntimeException(error);
                reloaded = true; reloadAt = adaptationTicks;
            }));
        }
        if (reloading && reloaded && adaptationTicks > reloadAt + 100) {
            var data = AtlasClient.data(); var snap = data.surfaces().snapshot(8192, 8192, 8, 8);
            int rgb = snap.packed(8194, 8194) & 0xFFFFFF;
            if (rgb == remoteOriginal && adaptationTicks < reloadAt + 600) return;
            check(rgb == 0xEE44AA && rgb != remoteOriginal, "actual resource-pack reload recolors distant saved terrain without revisiting");
            check((data.cell(8194, 8194).color() & 0xFFFFFF) == rgb, "recolored overview agrees with detailed surface data");
            check(mc.level.getChunkSource().getChunk(512, 512, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null,
                "recolor never loads remote world chunks");
            data.flush().join();
            realmsTesting = true; mc.setScreen(null); hoverTesting = false;
            check(com.tamikip.atlas.AtlasConfig.REGION_MODE.get() == com.tamikip.atlas.AtlasConfig.RegionMode.DEFAULT,
                "new installations default to biome mode");
            var container = net.neoforged.fml.ModList.get().getModContainerById("traveler_atlas").orElseThrow();
            var factory = container.getCustomExtension(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class).orElseThrow();
            check(factory.createScreen(container, null) instanceof net.neoforged.neoforge.client.gui.ConfigurationScreen,
                "native mod configuration screen registered");
            com.tamikip.atlas.AtlasConfig.REGION_MODE.set(com.tamikip.atlas.AtlasConfig.RegionMode.RPG_REALMS);
            AtlasClient.ensureSession(); check(data.regions() == null, "RPG mode keeps default rendering in non-RPG dimensions");
            mc.options.renderDistance().set(3);
            mc.getSingleplayerServer().execute(() -> {
                var level = mc.getSingleplayerServer().getLevel(REALMS);
                var layout = com.tamikip.atlas.RealmBridge.describe(level);
                check(layout != null && layout.version() == 5, "actual RPG generator layout is read through its codec");
                var overlay = com.tamikip.atlas.RealmBridge.create(layout);
                var terrain = com.tamikip.rpgworld.RealmBiomes.terrain(level.getChunkSource().randomState().sampler());
                for (int z = -30000; z <= 30000; z += 6000) for (int x = -30000; x <= 30000; x += 6000) {
                    var point = terrain.sample(x + 2, z + 2);
                    check(overlay.id(x, z).equals("rpgworld:" + point.realm().id() + "/" + point.gridX() + "/" + point.gridZ()),
                        "client plate identity matches seeded server generator at " + x + "," + z);
                }
                var legacyLayout = new com.tamikip.atlas.RealmBridge.Layout(layout.seed(), 4, layout.modVersion());
                var legacy = com.tamikip.atlas.RealmBridge.create(legacyLayout);
                var old = new com.tamikip.rpgworld.gen.RealmTerrain(layout.seed(), 4).sample(-29998, 18002);
                check(legacy.id(-30000, 18000).equals("rpgworld:" + old.realm().id() + "/" + old.gridX() + "/" + old.gridZ()),
                    "legacy v4 layout is preserved");
                check(com.tamikip.atlas.RealmBridge.create(new com.tamikip.atlas.RealmBridge.Layout(layout.seed(), 5, "mismatched")) == null,
                    "mismatched RPG versions do not invent plate boundaries");
                String crown = overlay.id(0, 0); int border = 128;
                while (border < 30000 && overlay.id(border, 0).equals(crown)) border += 128;
                while (!overlay.id(border - 4, 0).equals(crown)) border -= 4;
                realmBorder = new BlockPos(border, 130, 0);
                var p = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                p.teleportTo(level, border + .5, 150, .5, Set.of(), 0, 0);
                p.getAbilities().flying = true; p.onUpdateAbilities();
            });
        }
    }
    private void verifyRealms() {
        var mc = Minecraft.getInstance();
        if (realmBorder == null || mc.level.dimension() != REALMS) return;
        realmTicks++; var data = AtlasClient.data();
        if (realmTicks == 180) {
            check(data.regions() != null, "server layout synchronized to client in RPG dimension");
            leftPlate = data.regionId(realmBorder.getX() - 24, 2); rightPlate = data.regionId(realmBorder.getX() + 24, 2);
            check(leftPlate != null && rightPlate != null && !leftPlate.equals(rightPlate), "explored cells on opposite sides use distinct plates");
            check(Names.region(leftPlate).getString().equals("艾瑟兰王域"), "RPG region names use actual localized realm names");
            mc.setScreen(new AtlasScreen()); var map = (AtlasScreen) mc.screen; map.view.scale = 2;
        }
        if (realmTicks == 215) {
            var map = (AtlasScreen) mc.screen;
            hoverX = map.width / 2 - 60; hoverY = map.height / 2 + 18; hoverTesting = true;
        }
        if (realmTicks == 270) {
            var map = (AtlasScreen) mc.screen;
            check(leftPlate.equals(map.hoveredBiome()) && map.biomeLift() > 3.9, "native hover raises a whole RPG plate and reports realm identity");
            capture = "atlas-rpg-realms.png";
        }
        if (realmTicks == 280) {
            var map = (AtlasScreen) mc.screen; map.mouseClicked(70, 80, 0); editBox().setValue("艾瑟兰王域"); hoverTesting = false;
        }
        if (realmTicks == 305) {
            var map = (AtlasScreen) mc.screen;
            check(map.searchResultCount() == 1, "realm search deduplicates all explored tiles of one plate");
            editBox().setValue("minecraft:plains");
        }
        if (realmTicks == 325) {
            check(((AtlasScreen) mc.screen).searchResultCount() == 0, "RPG search excludes biome subdivisions");
            com.tamikip.atlas.AtlasConfig.REGION_MODE.set(com.tamikip.atlas.AtlasConfig.RegionMode.DEFAULT);
            AtlasClient.ensureSession(); check(data.regions() == null, "live switch restores default biome grouping");
            editBox().setValue(""); mc.setScreen(null);
            com.tamikip.atlas.AtlasConfig.REGION_MODE.set(com.tamikip.atlas.AtlasConfig.RegionMode.RPG_REALMS);
            AtlasClient.ensureSession(); check(data.regions() != null, "live switch back restores seeded plates without rescanning");
            com.tamikip.atlas.AtlasConfig.SPEC.save(); data.flush().join();
            teleports = new TeleportVerification(ClientVerification::check, image -> capture = image, () -> {
                try { Files.writeString(OUT.resolve("client-validation.json"), "{\"status\":\"passed\",\"checks\":" + checks + ",\"markers\":" + markerCount + ",\"regions\":" + data.regionCount() + "}"); }
                catch (Exception e) { throw new RuntimeException(e); }
                mc.stop();
            });
        }
    }
    private void teleportNether(int index, int dx, int dz) {
        var server = Minecraft.getInstance().getSingleplayerServer(); var level = server.getLevel(Level.NETHER);
        int x = netherOrigins[index].getX() + dx, z = netherOrigins[index].getZ() + dz;
        level.getChunk(x >> 4, z >> 4);
        var player = server.getPlayerList().getPlayers().getFirst();
        player.teleportTo(level, x + .5, netherOrigins[index].getY(), z + .5, Set.of(), 0, 0);
        player.getAbilities().flying = true; player.onUpdateAbilities();
    }
    private EditBox editBox() {
        return Minecraft.getInstance().screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
    }
    private void selectHoverPoint(AtlasScreen map, String wanted, String different) {
        var data = AtlasClient.data();
        for (int sy = 150; sy < map.height - 90; sy += 13) for (int sx = 130; sx < map.width - 230; sx += 13) {
            int wx = (int) Math.floor(map.view.worldX(sx, map.width)), wz = (int) Math.floor(map.view.worldZ(sy, map.height));
            var cell = data.cell(wx, wz);
            if (cell == null || cell.isVoid() || wanted != null && !wanted.equals(cell.biome()) || cell.biome().equals(different)) continue;
            boolean inside = true;
            for (int dz = -12; dz <= 12; dz += 12) for (int dx = -12; dx <= 12; dx += 12) {
                var neighbor = data.cell(wx + dx, wz + dz);
                if (neighbor == null || neighbor.isVoid() || !neighbor.biome().equals(cell.biome())) inside = false;
            }
            if (!inside) continue;
            hoverX = sx; hoverY = sy; expectedBiome = cell.biome(); return;
        }
        throw new AssertionError("No visible biome interior for hover verification");
    }
    private void screenFrame(ScreenEvent.Render.Pre event) {
        if (hoverTesting && event.getScreen() instanceof AtlasScreen map) {
            event.setCanceled(true); map.render(event.getGuiGraphics(), hoverX, hoverY, event.getPartialTick());
        }
    }
    private void teleport(int dx, int dz) {
        var server = Minecraft.getInstance().getSingleplayerServer(); var level = server.overworld();
        int x = origin.getX() + dx, z = origin.getZ() + dz;
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        var player = server.getPlayerList().getPlayers().getFirst();
        player.teleportTo(level, x + .5, y + 2, z + .5, Set.of(), 0, 0);
        player.getAbilities().flying = true; player.onUpdateAbilities();
    }
    private void teleportEnd(int x, int z) {
        var server = Minecraft.getInstance().getSingleplayerServer(); var level = server.getLevel(Level.END);
        level.getChunk(x >> 4, z >> 4);
        var player = server.getPlayerList().getPlayers().getFirst();
        player.teleportTo(level, x + .5, 110, z + .5, Set.of(), 0, 0);
        player.getAbilities().flying = true; player.onUpdateAbilities();
    }
    private void teleportStarlight(int dx, int dz) {
        var server = Minecraft.getInstance().getSingleplayerServer(); var level = server.getLevel(STARLIGHT);
        int x = starlightOrigin.getX() + dx, z = starlightOrigin.getZ() + dz;
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        var player = server.getPlayerList().getPlayers().getFirst();
        player.teleportTo(level, x + .5, y + 8, z + .5, Set.of(), 0, 0);
        player.getAbilities().flying = true; player.onUpdateAbilities();
    }
    private void frame(RenderFrameEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!hidden) { org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow()); hidden = true; }
        if (capture == null) return;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(OUT.resolve(capture)); }
        catch (Exception e) { throw new RuntimeException(e); }
        capture = null;
    }
}
