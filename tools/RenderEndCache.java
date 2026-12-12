import com.tamikip.atlas.data.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class RenderEndCache {
    public static void main(String[] args) throws Exception {
        var data = new AtlasData(Path.of(args[0]), "minecraft:the_end", 0);
        int radius = 160, density = 3, size = radius * 2 * density;
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        graphics.setColor(new java.awt.Color(0x142B36)); graphics.fillRect(0, 0, size, size);
        for (int tz = -1; tz <= 0; tz++) for (int tx = -1; tx <= 0; tx++) {
            var tile = data.tile(tx, tz, false); if (tile == null) continue;
            var raster = new Cartography(data, tile).rasterPart(0, 0, AtlasData.SPAN, density, true);
            var part = new BufferedImage(raster.size(), raster.size(), BufferedImage.TYPE_INT_ARGB);
            part.setRGB(0, 0, raster.size(), raster.size(), raster.colors(), 0, raster.size());
            graphics.drawImage(part, (tx * AtlasData.SPAN + radius) * density - Cartography.GUTTER,
                (tz * AtlasData.SPAN + radius) * density - Cartography.GUTTER, null);
        }
        graphics.dispose(); ImageIO.write(image, "png", Path.of(args[1]).toFile());
        System.out.println("END_CACHE_PREVIEW " + args[1]);
    }
}
