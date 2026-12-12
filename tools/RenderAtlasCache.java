import com.tamikip.atlas.data.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class RenderAtlasCache {
    public static void main(String[] args) throws Exception {
        var data = new AtlasData(Path.of(args[0]));
        int cx = Integer.parseInt(args[2]), cz = Integer.parseInt(args[3]);
        int radius = Integer.parseInt(args[4]), density = Integer.parseInt(args[5]);
        int minX = cx - radius, minZ = cz - radius, size = radius * 2 * density;
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        graphics.setColor(new java.awt.Color(0x142B36)); graphics.fillRect(0, 0, size, size);
        for (int tz = Math.floorDiv(minZ, 256); tz <= Math.floorDiv(cz + radius - 1, 256); tz++)
            for (int tx = Math.floorDiv(minX, 256); tx <= Math.floorDiv(cx + radius - 1, 256); tx++) {
                var tile = data.tile(tx, tz, false); if (tile == null) continue;
                var raster = new Cartography(data, tile).rasterPart(0, 0, 256, density, true);
                var part = new BufferedImage(raster.size(), raster.size(), BufferedImage.TYPE_INT_ARGB);
                part.setRGB(0, 0, raster.size(), raster.size(), raster.colors(), 0, raster.size());
                graphics.drawImage(part, (tx * 256 - minX) * density - Cartography.GUTTER,
                    (tz * 256 - minZ) * density - Cartography.GUTTER, null);
            }
        graphics.dispose(); ImageIO.write(image, "png", Path.of(args[1]).toFile());
        System.out.println("ATLAS_CACHE_PREVIEW " + args[1]);
    }
}
