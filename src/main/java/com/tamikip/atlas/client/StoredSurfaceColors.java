package com.tamikip.atlas.client;

import com.tamikip.atlas.data.SurfaceData;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import java.util.*;

public final class StoredSurfaceColors implements BlockAndTintGetter, SurfaceData.ColorResolver {
    private record Material(BlockState state, Biome biome) {}
    private final ClientLevel level;
    private final Map<SurfaceData.Source, Material> decoded = new HashMap<>();
    private final Set<SurfaceData.Source> failed = new HashSet<>();
    private static final Map<BlockState, String> STATES = new IdentityHashMap<>();
    private final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
    private Material material;
    public StoredSurfaceColors(ClientLevel level) { this.level = level; }
    public static SurfaceData.Source source(BlockState state, String biome, boolean fluid) {
        return new SurfaceData.Source(STATES.computeIfAbsent(state, value -> NbtUtils.writeBlockState(value).toString()), biome, fluid);
    }
    public void clear() { decoded.clear(); failed.clear(); STATES.clear(); }
    @Override public int color(SurfaceData.Source source, int x, int y, int z, int packed) {
        if (failed.contains(source)) return packed;
        try {
            material = decoded.get(source);
            if (material == null) {
                var tag = TagParser.parseTag(source.state());
                var id = ResourceLocation.tryParse(tag.getString("Name"));
                var biomeId = ResourceLocation.tryParse(source.biome());
                var biome = biomeId == null ? null : level.registryAccess().registryOrThrow(Registries.BIOME).get(biomeId);
                if (id == null || !BuiltInRegistries.BLOCK.containsKey(id) || biome == null) { failed.add(source); return packed; }
                material = new Material(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag), biome);
                decoded.put(source, material);
            }
            position.set(x, y, z);
            if (source.fluid() && material.state.getFluidState().isEmpty()) return packed;
            return source.fluid() ? SurfaceSampler.fluid(material.state.getFluidState(), this, position)
                : SurfaceSampler.block(material.state, this, position);
        } catch (Exception error) {
            failed.add(source);
            System.getLogger("TravelerAtlas").log(System.Logger.Level.WARNING, "Keeping recorded color for unavailable material " + source.state(), error);
            return packed;
        }
    }
    @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) { return resolver.getColor(material.biome, pos.getX(), pos.getZ()); }
    @Override public BlockState getBlockState(BlockPos pos) { return position.equals(pos) ? material.state : Blocks.AIR.defaultBlockState(); }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public int getHeight() { return level.getHeight(); }
    @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    @Override public float getShade(Direction face, boolean shade) { return 1; }
    @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
}
