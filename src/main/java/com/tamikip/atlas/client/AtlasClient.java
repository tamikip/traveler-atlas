package com.tamikip.atlas.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.tamikip.atlas.*;
import com.tamikip.atlas.data.AtlasData;
import com.tamikip.atlas.data.SurfaceData;
import com.tamikip.atlas.data.Cartography;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.*;

@EventBusSubscriber(modid = TravelerAtlas.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AtlasClient {
    public static final KeyMapping OPEN = new KeyMapping("key.traveler_atlas.open", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.traveler_atlas");
    private static AtlasData atlas;
    private static final MapTextures mapTextures = new MapTextures();
    private static final MapFog mapFog = new MapFog();
    private static AtlasData renderedData;
    private static com.tamikip.atlas.data.RegionOverlay renderedRegions;
    private static com.tamikip.atlas.data.WaypointData waypoints;
    private static String dimension = "", world = "", serverWorld = "";
    private static Object connection;
    private static long ticks;
    private static int cursor;
    private static int pendingX, pendingZ, pendingColumn = -1;
    private static StoredSurfaceColors storedColors;
    private static boolean keysChecked;
    private static final Map<String, com.tamikip.atlas.data.RegionOverlay> realmLayouts = new HashMap<>();
    private static final List<int[]> OFFSETS = new ArrayList<>();
    private static final Map<Long, Long> scanned = new HashMap<>();
    static {
        for (int z = -7; z <= 7; z++) for (int x = -7; x <= 7; x++)
            if (x * x + z * z <= 49) OFFSETS.add(new int[]{x, z});
        OFFSETS.sort(Comparator.comparingInt(p -> p[0] * p[0] + p[1] * p[1]));
    }
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
        TravelerAtlas.receiver = AtlasClient::receive;
        TravelerAtlas.realmReceiver = AtlasClient::receiveRealm;
        TravelerAtlas.anchorReceiver = AnchorClient::receive;
        TravelerAtlas.teleportReceiver = AnchorClient::receive;
        net.neoforged.fml.ModList.get().getModContainerById(TravelerAtlas.ID).orElseThrow().registerExtensionPoint(
            net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
            (net.neoforged.neoforge.client.gui.IConfigScreenFactory) net.neoforged.neoforge.client.gui.ConfigurationScreen::new);
        NeoForge.EVENT_BUS.addListener(AtlasClient::tick);
        NeoForge.EVENT_BUS.addListener(AtlasClient::logout);
    }
    @SubscribeEvent public static void models(ModelEvent.BakingCompleted event) {
        Minecraft.getInstance().execute(AtlasClient::refreshColors);
    }
    public static void refreshColors() {
        resetRendering();
        SurfaceSampler.clear(); scanned.clear(); pendingColumn = -1;
        if (storedColors != null) storedColors.clear();
        if (atlas != null) atlas.surfaces().invalidateColors();
    }
    public static AtlasData data() { return atlas; }
    static MapTextures mapTextures(AtlasData data) {
        var regions = data == null ? null : data.regions();
        if (renderedData != data || renderedRegions != regions) {
            mapTextures.close(); renderedData = data; renderedRegions = regions;
        }
        return mapTextures;
    }
    static MapFog mapFog() { return mapFog; }
    private static void resetRendering() {
        mapTextures.close(); mapFog.close(); renderedData = null; renderedRegions = null;
    }
    public static com.tamikip.atlas.data.WaypointData waypoints() { return waypoints; }
    public static String dimension() { return dimension; }
    public static boolean structureSupport() {
        var mc = Minecraft.getInstance();
        return mc.getConnection() != null && mc.getConnection().hasChannel(DiscoveryPayload.TYPE);
    }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
    private static void reset() {
        resetRendering();
        if (atlas != null) atlas.close();
        atlas = null; waypoints = null; storedColors = null; pendingColumn = -1;
        connection = null; world = ""; dimension = ""; serverWorld = ""; scanned.clear();
        realmLayouts.clear();
        AnchorClient.reset();
    }
    public static void ensureSession() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (connection != mc.getConnection()) { reset(); connection = mc.getConnection(); }
        String nextDimension = mc.level.dimension().location().toString();
        String nextWorld = serverWorld;
        if (nextWorld.isEmpty()) {
            var server = mc.getSingleplayerServer();
            if (server != null) nextWorld = "local:" + server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize();
            else nextWorld = "remote:" + (mc.getCurrentServer() == null ? "unknown" : mc.getCurrentServer().ip);
        }
        if (nextWorld.equals(world) && nextDimension.equals(dimension) && atlas != null) { updateRegions(); return; }
        resetRendering();
        if (atlas != null) atlas.close();
        world = nextWorld; dimension = nextDimension; scanned.clear(); cursor = 0; pendingColumn = -1;
        storedColors = new StoredSurfaceColors(mc.level);
        String key = UUID.nameUUIDFromBytes((world + ":" + mc.player.getUUID()).getBytes(StandardCharsets.UTF_8)).toString();
        Path root = mc.gameDirectory.toPath().resolve("traveler_atlas_data").resolve(key)
            .resolve(UUID.nameUUIDFromBytes(dimension.getBytes(StandardCharsets.UTF_8)).toString());
        var biomes = mc.level.registryAccess().registryOrThrow(Registries.BIOME);
        waypoints = new com.tamikip.atlas.data.WaypointData(root.resolve("waypoints.bin"));
        atlas = new AtlasData(root, dimension, mc.level.getMinBuildHeight(), cell -> {
            if (cell.isVoid() || cell.biome().startsWith("minecraft:") || (cell.color() & Cartography.SAMPLED_FLAG) != 0) return cell;
            var id = net.minecraft.resources.ResourceLocation.tryParse(cell.biome());
            var biome = id == null ? null : biomes.get(id);
            if (biome == null) return cell;
            int color = MapPalette.water(cell.color()) ? Cartography.WATER_FLAG | biome.getWaterColor() : MapPalette.color(cell.biome(), biome);
            return new AtlasData.Cell(cell.biome(), color | Cartography.SAMPLED_FLAG, cell.height());
        });
        updateRegions();
    }
    private static void updateRegions() {
        atlas.regions(AtlasConfig.REGION_MODE.get() == AtlasConfig.RegionMode.RPG_REALMS ? realmLayouts.get(dimension) : null);
    }
    private static void receiveRealm(RealmLayoutPayload packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().toString().equals(packet.dimension())) return;
        ensureSession(); serverWorld = packet.world(); ensureSession();
        var regions = RealmBridge.create(packet.layout());
        if (regions == null) realmLayouts.remove(packet.dimension()); else realmLayouts.put(packet.dimension(), regions);
        updateRegions();
    }
    private static void receive(DiscoveryPayload packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().toString().equals(packet.dimension())) return;
        ensureSession(); serverWorld = packet.world(); ensureSession();
        if (!packet.structure().isEmpty()) {
            var marker = new AtlasData.Marker(packet.structure(), packet.x(), packet.y(), packet.z());
            if (atlas.discover(marker)) mc.gui.setOverlayMessage(Component.translatable("atlas.discovered", Names.structure(marker.id())), false);
        }
    }
    private static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!keysChecked) { migrateXaeroKey(); keysChecked = true; }
        if (mc.level == null || mc.player == null) { while (OPEN.consumeClick()) {} return; }
        ensureSession(); ticks++; AnchorClient.tick();
        while (OPEN.consumeClick()) if (mc.screen == null) mc.setScreen(new AtlasScreen());
        sample();
        atlas.surfaces().recolor(storedColors, (x, z, packed) -> {
            if (Math.floorMod(x, AtlasData.CELL) != 2 || Math.floorMod(z, AtlasData.CELL) != 2) return;
            var cell = atlas.cell(x, z);
            if (cell == null || cell.isVoid() || (cell.color() & Cartography.SAMPLED_FLAG) == 0) return;
            int color = packed & 0xFFFFFF | Cartography.SAMPLED_FLAG;
            if (SurfaceData.kind(packed) == SurfaceData.WATER) color |= Cartography.WATER_FLAG;
            atlas.put(x, z, cell.biome(), color, cell.height());
        }, System.nanoTime() + 1_000_000, 4096);
        if (ticks % 100 == 0) atlas.flush();
        if (ticks % 1200 == 0) scanned.entrySet().removeIf(e -> ticks - e.getValue() > 1200);
    }
    private static void migrateXaeroKey() {
        var mc = Minecraft.getInstance();
        Path folder = mc.gameDirectory.toPath().resolve("config/traveler_atlas");
        Path done = folder.resolve("key-migration.done");
        if (Files.exists(done) || !OPEN.matches(GLFW.GLFW_KEY_M, 0)) return;
        for (var key : mc.options.keyMappings) {
            if (!key.getName().equals("gui.xaero_open_map") || !key.same(OPEN)) continue;
            boolean nFree = Arrays.stream(mc.options.keyMappings).noneMatch(k -> k.matches(GLFW.GLFW_KEY_N, 0));
            try {
                Files.createDirectories(folder);
                Path backup = folder.resolve("options-before-key-migration.txt");
                Path options = mc.gameDirectory.toPath().resolve("options.txt");
                if (Files.isRegularFile(options) && !Files.exists(backup)) Files.copy(options, backup);
                key.setKey(nFree ? InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_N) : InputConstants.UNKNOWN);
                KeyMapping.resetMapping(); mc.options.save();
                Files.writeString(done, "Xaero map moved from M to " + (nFree ? "N" : "unbound") + ". Change either binding in Controls.\n");
            } catch (java.io.IOException e) {
                System.getLogger("TravelerAtlas").log(System.Logger.Level.WARNING, "Could not save key migration", e);
            }
            return;
        }
    }
    private static void sample() {
        var mc = Minecraft.getInstance(); var level = mc.level;
        var playerChunk = mc.player.chunkPosition();
        long deadline = System.nanoTime() + 2_000_000;
        var registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        var pos = new BlockPos.MutableBlockPos();
        int completed = 0;
        if (Math.abs(pendingX - playerChunk.x) > 7 || Math.abs(pendingZ - playerChunk.z) > 7) pendingColumn = -1;
        while (completed < 2 && System.nanoTime() < deadline) {
            if (pendingColumn < 0) {
                for (int tries = 0; tries < OFFSETS.size(); tries++) {
                    int[] offset = OFFSETS.get(cursor); cursor = (cursor + 1) % OFFSETS.size();
                    int cx = playerChunk.x + offset[0], cz = playerChunk.z + offset[1];
                    if (ticks - scanned.getOrDefault(AtlasData.key(cx, cz), -1000L) < 300
                        || level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) == null) continue;
                    pendingX = cx; pendingZ = cz; pendingColumn = 0; break;
                }
                if (pendingColumn < 0) return;
            }
            int cx = pendingX, cz = pendingZ;
            var chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) { pendingColumn = -1; continue; }
            while (pendingColumn < 256) {
                if ((pendingColumn & 7) == 0 && System.nanoTime() >= deadline) return;
                int at = pendingColumn++, x = at & 15, z = at >> 4;
                int wx = cx * 16 + x, wz = cz * 16 + z;
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                while (y > level.getMinBuildHeight()) {
                    var state = chunk.getBlockState(pos.set(wx, y, wz));
                    if (!state.isAir() && (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty()
                        || state.getBlock() instanceof CropBlock || state.is(Blocks.SNOW))) break;
                    y--;
                }
                boolean caveWall = false;
                if (level.dimensionType().hasCeiling()) {
                    int roof = Math.min(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) + 3,
                        Math.min(level.getMaxBuildHeight() - 1, level.getMinBuildHeight() + level.dimensionType().logicalHeight() - 1));
                    y = com.tamikip.atlas.data.CavernSurface.find(level.getMinBuildHeight(), roof,
                        height -> !chunk.getBlockState(pos.set(wx, height, wz)).isAir());
                    if (y < level.getMinBuildHeight() || y == chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z)
                        && chunk.getBlockState(pos.set(wx, y, wz)).is(Blocks.BEDROCK)) {
                        int wall = roof;
                        while (wall >= level.getMinBuildHeight() && chunk.getBlockState(pos.set(wx, wall, wz)).isAir()) wall--;
                        if (wall >= level.getMinBuildHeight()) {
                            caveWall = true; y = wall;
                            while (y > level.getMinBuildHeight() && chunk.getBlockState(pos.set(wx, y, wz)).is(Blocks.BEDROCK)) y--;
                        }
                    }
                }
                pos.set(wx, y, wz);
                var surface = chunk.getBlockState(pos);
                var fluid = surface.getFluidState();
                int kind = caveWall ? SurfaceData.CAVE_WALL : material(surface), top = y, surfaceColor = surface.getMapColor(level, pos).col;
                boolean liquid = !fluid.isEmpty() && (surface.getBlock() instanceof LiquidBlock || surface.getRenderShape() == RenderShape.INVISIBLE);
                if (liquid) kind = fluid.is(FluidTags.LAVA) ? SurfaceData.LAVA : SurfaceData.WATER;
                var biomeHolder = level.getBiome(pos);
                var biome = biomeHolder.value();
                var id = registry.getKey(biome);
                boolean sampled = !dimension.equals("minecraft:overworld") || level.dimensionType().hasCeiling() || biomeHolder.is(BiomeTags.IS_NETHER)
                    || id != null && !id.getNamespace().equals("minecraft")
                    || !BuiltInRegistries.BLOCK.getKey(surface.getBlock()).getNamespace().equals("minecraft");
                if (sampled && kind != SurfaceData.VOID)
                    surfaceColor = liquid ? SurfaceSampler.fluid(fluid, level, pos) : SurfaceSampler.block(surface, level, pos);
                int floor = Math.max(level.getMinBuildHeight(), y - 48);
                while (y > floor) {
                    var state = chunk.getBlockState(pos.set(wx, y, wz));
                    if (!state.isAir() && !foliage(state)
                        && (kind != SurfaceData.WATER || state.getFluidState().getFluidType() != fluid.getFluidType())
                        && (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty()
                            || state.getBlock() instanceof CropBlock || state.is(Blocks.SNOW))) break;
                    y--;
                }
                var source = kind == SurfaceData.VOID || id == null ? null : StoredSurfaceColors.source(surface, id.toString(), liquid);
                atlas.surfaces().put(wx, wz, surfaceColor, kind | (sampled ? SurfaceData.SAMPLED : 0), y, top, source);
                if (x % AtlasData.CELL != 2 || z % AtlasData.CELL != 2) continue;
                if (id == null) continue;
                int color = sampled ? surfaceColor : MapPalette.color(id.toString(), biome);
                if (kind == SurfaceData.WATER) color = sampled ? Cartography.WATER_FLAG | surfaceColor : MapPalette.water(color) ? color : 0x438F99;
                if (kind == SurfaceData.LAVA) color = sampled ? surfaceColor : 0xCD8051;
                if (sampled) color |= Cartography.SAMPLED_FLAG;
                if (kind == SurfaceData.VOID) color = 0;
                atlas.put(wx, wz, id.toString(), color, kind == SurfaceData.WATER ? top : y);
            }
            scanned.put(AtlasData.key(cx, cz), ticks); pendingColumn = -1; completed++;
        }
    }
    private static boolean foliage(BlockState state) {
        return state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(BlockTags.WART_BLOCKS);
    }
    private static int material(BlockState state) {
        var block = state.getBlock();
        if (state.isAir()) return SurfaceData.VOID;
        if (block == Blocks.OBSIDIAN || block == Blocks.CRYING_OBSIDIAN) return SurfaceData.OBSIDIAN;
        if (block == Blocks.END_STONE) return SurfaceData.END_STONE;
        if (block == Blocks.BEDROCK || block == Blocks.IRON_BARS || block == Blocks.END_PORTAL
            || block == Blocks.END_PORTAL_FRAME) return SurfaceData.STONEWORK;
        if (foliage(state)) return SurfaceData.LEAVES;
        if (block == Blocks.DIRT_PATH || block == Blocks.GRAVEL) return SurfaceData.PATH;
        if (block instanceof CropBlock || block == Blocks.FARMLAND) return SurfaceData.CROP;
        if (block == Blocks.SNOW || block == Blocks.SNOW_BLOCK || block == Blocks.POWDER_SNOW) return SurfaceData.SNOW;
        if (block instanceof IceBlock) return SurfaceData.ICE;
        if (state.is(BlockTags.SAND)) return SurfaceData.SAND;
        String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (state.is(BlockTags.PLANKS) || block instanceof StairBlock || block instanceof SlabBlock
            || block instanceof WallBlock || block instanceof FenceBlock || name.contains("bricks")
            || name.contains("glass") || name.contains("terracotta") || name.contains("concrete")
            || name.contains("wool") || name.contains("cobblestone") || name.contains("polished")) return SurfaceData.ROOF;
        if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
            || block == Blocks.CALCITE || block == Blocks.TUFF) return SurfaceData.ROCK;
        return SurfaceData.GROUND;
    }
}
