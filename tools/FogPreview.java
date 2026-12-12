import com.tamikip.atlas.data.FogPaint;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public final class FogPreview {
    public static void main(String[] args) throws Exception {
        var image = new BufferedImage(1024, 640, BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < image.getHeight(); z++) for (int x = 0; x < image.getWidth(); x++)
            image.setRGB(x, z, FogPaint.color(x / 1.35 - 600, z / 1.35 - 400));
        ImageIO.write(image, "png", new File(args[0]));
    }
}
