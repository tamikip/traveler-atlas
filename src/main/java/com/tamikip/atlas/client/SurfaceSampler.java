package com.tamikip.atlas.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.textures.FluidSpriteCache;
import java.util.*;

public final class SurfaceSampler {
    private record Layer(int rgb, int tint, double area) {}
    private static final Map<BlockState, List<Layer>> MODELS = new IdentityHashMap<>();
    private static final Map<SpriteContents, Integer> SPRITES = new IdentityHashMap<>();
    private static final Set<BlockState> WARNED = Collections.newSetFromMap(new IdentityHashMap<>());
    public static void clear() { MODELS.clear(); SPRITES.clear(); WARNED.clear(); }
    public static int block(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        try {
            if (MODELS.size() > 4096) { MODELS.clear(); SPRITES.clear(); }
            var layers = MODELS.computeIfAbsent(state, SurfaceSampler::layers);
            if (layers.isEmpty()) return state.getMapColor(level, pos).col;
            double r = 0, g = 0, b = 0, weight = 0;
            for (var layer : layers) {
                int tint = layer.tint < 0 ? -1 : Minecraft.getInstance().getBlockColors().getColor(state, level, pos, layer.tint);
                int color = multiply(layer.rgb, tint);
                r += (color >> 16 & 255) * layer.area; g += (color >> 8 & 255) * layer.area; b += (color & 255) * layer.area;
                weight += layer.area;
            }
            return (int) (r / weight) << 16 | (int) (g / weight) << 8 | (int) (b / weight);
        } catch (RuntimeException error) {
            if (WARNED.add(state)) System.getLogger("TravelerAtlas").log(System.Logger.Level.WARNING,
                "Using map-color fallback for " + state, error);
            return state.getMapColor(level, pos).col;
        }
    }
    public static int fluid(FluidState fluid, BlockAndTintGetter level, BlockPos pos) {
        var extension = IClientFluidTypeExtensions.of(fluid);
        int tint = extension.getTintColor(fluid, level, pos);
        var sprite = FluidSpriteCache.getFluidSprites(level, pos, fluid)[0];
        return sprite == null ? tint & 0xFFFFFF : multiply(average(sprite.contents()), tint);
    }
    private static List<Layer> layers(BlockState state) {
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var random = RandomSource.create(0);
        var quads = new ArrayList<BakedQuad>(model.getQuads(state, Direction.UP, random, ModelData.EMPTY, null));
        random.setSeed(0);
        for (var quad : model.getQuads(state, null, random, ModelData.EMPTY, null))
            if (quad.getDirection() == Direction.UP) quads.add(quad);
        if (quads.isEmpty()) {
            var sprite = model.getParticleIcon(ModelData.EMPTY);
            if (sprite.contents().name().getPath().equals("missingno")) return List.of();
            return List.of(new Layer(average(sprite.contents()), 0, 1));
        }
        return quads.stream().map(q -> new Layer(average(q.getSprite().contents()), q.getTintIndex(), projectedArea(q.getVertices()))).toList();
    }
    public static double projectedArea(int[] vertices) {
        int stride = vertices.length / 4;
        if (stride < 3) return 1;
        double area = 0;
        for (int i = 0; i < 4; i++) {
            int a = i * stride, b = (i + 1) % 4 * stride;
            area += (double) Float.intBitsToFloat(vertices[a]) * Float.intBitsToFloat(vertices[b + 2])
                - (double) Float.intBitsToFloat(vertices[b]) * Float.intBitsToFloat(vertices[a + 2]);
        }
        return Double.isFinite(area) ? Math.max(.000001, Math.abs(area) * .5) : 1;
    }
    private static int average(SpriteContents contents) {
        return SPRITES.computeIfAbsent(contents, sprite -> {
            var image = sprite.getOriginalImage();
            int width = image.getWidth(), height = image.getHeight();
            long r = 0, g = 0, b = 0, weight = 0;
            for (int y = 0; y < height; y += Math.max(1, height / 32))
                for (int x = 0; x < width; x += Math.max(1, width / 32)) {
                    int abgr = image.getPixelRGBA(x, y), alpha = abgr >>> 24;
                    r += (abgr & 255) * alpha; g += (abgr >> 8 & 255) * alpha; b += (abgr >> 16 & 255) * alpha; weight += alpha;
                }
            return weight == 0 ? 0xFFFFFF : (int) (r / weight) << 16 | (int) (g / weight) << 8 | (int) (b / weight);
        });
    }
    private static int multiply(int rgb, int tint) {
        return ((rgb >> 16 & 255) * (tint >> 16 & 255) / 255) << 16
            | ((rgb >> 8 & 255) * (tint >> 8 & 255) / 255) << 8 | (rgb & 255) * (tint & 255) / 255;
    }
}
