import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Reproducible, antialiased quest interface artwork. */
public final class QuestArtwork {
    private static Graphics2D g;
    private static Shape polygon(double... p) {
        var path = new Path2D.Double(); path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        path.closePath(); return path;
    }
    private static void fill(double... p) { g.fill(polygon(p)); }
    private static void diamond(double x, double y, double r, boolean solid) {
        var shape = polygon(x, y - r, x + r, y, x, y + r, x - r, y);
        if (solid) g.fill(shape); else g.draw(shape);
    }
    private static void line(double... p) {
        var path = new Path2D.Double(); path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        g.draw(path);
    }
    private static void star(double x, double y, double outer, double inner) {
        var path = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4 - Math.PI / 2, r = (i & 1) == 0 ? outer : inner;
            if (i == 0) path.moveTo(x + Math.cos(angle) * r, y + Math.sin(angle) * r);
            else path.lineTo(x + Math.cos(angle) * r, y + Math.sin(angle) * r);
        }
        path.closePath(); g.fill(path);
    }
    private static void exclamation() {
        var p = new Path2D.Double(); p.moveTo(43, 27); p.curveTo(37, 11, 64, 11, 58, 29);
        p.lineTo(53, 59); p.lineTo(47, 59); p.closePath(); g.fill(p);
        g.fill(new Ellipse2D.Double(44, 66, 12, 12));
    }
    private static void gem(boolean alert) {
        g.setColor(new Color(65, 39, 100, 210)); star(50, 52, 44, 26);
        g.setPaint(new GradientPaint(30, 10, new Color(215, 195, 255), 65, 88, new Color(118, 80, 178)));
        star(50, 49, 40, 23);
        g.setColor(new Color(79, 49, 134)); star(50, 49, 33, 18);
        g.setPaint(new GradientPaint(25, 18, new Color(193, 150, 246), 75, 80, new Color(120, 85, 197)));
        star(50, 49, 28, 15);
        g.setColor(new Color(232, 219, 255));
        if (alert) {
            g.fill(new RoundRectangle2D.Double(46, 27, 8, 27, 6, 6));
            g.fill(new Ellipse2D.Double(46, 62, 8, 8));
        } else star(50, 49, 16, 5);
        g.setColor(new Color(250, 240, 255, 175));
        diamond(50, 10, 3, true); diamond(10, 49, 2, true); diamond(90, 49, 2, true);
    }
    public static void main(String[] args) throws Exception {
        var image = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 16; i++) {
            g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(i % 4 * 256, i / 4 * 256); g.scale(2.56, 2.56);
            g.clip(new Rectangle2D.Double(0, 0, 100, 100));
            g.setColor(Color.WHITE); g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (i) {
                case 0 -> {
                    diamond(29, 50, 17, true); diamond(71, 50, 17, true);
                    diamond(50, 29, 17, true); diamond(50, 71, 17, true);
                }
                case 1 -> {
                    diamond(50, 50, 37, false);
                    fill(50, 7, 57, 30, 53, 62, 47, 62, 43, 30);
                    fill(21, 33, 34, 40, 43, 65, 36, 62); fill(79, 33, 66, 40, 57, 65, 64, 62);
                    fill(35, 64, 50, 70, 65, 64, 60, 73, 50, 78, 40, 73);
                    diamond(50, 83, 6, true);
                }
                case 2 -> {
                    diamond(50, 54, 33, false);
                    g.fill(new Ellipse2D.Double(43, 11, 14, 15));
                    fill(44, 24, 56, 24, 53, 62, 47, 62); diamond(50, 75, 5, true);
                }
                case 3 -> {
                    diamond(50, 50, 39, false);
                    line(50, 17, 58, 37, 81, 50, 58, 61, 50, 83, 41, 61, 18, 50, 41, 38, 50, 17);
                    diamond(50, 50, 12, false);
                }
                case 4 -> exclamation();
                case 5 -> {
                    fill(21, 8, 79, 8, 79, 90, 50, 73, 21, 90);
                    g.setComposite(AlphaComposite.Clear); exclamation();
                }
                case 6 -> {
                    g.setColor(new Color(238, 235, 219)); g.fill(new Ellipse2D.Double(9, 9, 82, 82));
                    g.setColor(new Color(166, 167, 161)); g.setStroke(new BasicStroke(3)); g.draw(new Ellipse2D.Double(12, 12, 76, 76));
                    g.setColor(new Color(63, 72, 87)); g.setStroke(new BasicStroke(10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    line(32, 31, 68, 69); line(68, 31, 32, 69);
                }
                case 7 -> {
                    var p = new Path2D.Double(); p.moveTo(50, 90); p.curveTo(39, 69, 22, 52, 22, 34);
                    p.curveTo(22, -1, 78, -1, 78, 34); p.curveTo(78, 52, 61, 69, 50, 90); p.closePath(); g.fill(p);
                    g.setComposite(AlphaComposite.Clear); g.fill(new Ellipse2D.Double(39, 22, 22, 22));
                }
                case 8 -> {
                    g.setStroke(new BasicStroke(2));
                    g.draw(new Ellipse2D.Double(20, 20, 60, 60));
                    for (int j = 0; j < 8; j++) {
                        var t = g.getTransform(); g.rotate(j * Math.PI / 4, 50, 50);
                        diamond(50, 14, 9, false); line(43, 12, 40, 3, 47, 7); g.setTransform(t);
                    }
                    line(50, 20, 50, 73, 32, 80, 68, 80, 50, 73);
                    fill(50, 28, 58, 44, 50, 59, 42, 44);
                    line(31, 33, 35, 59, 45, 67); line(69, 33, 65, 59, 55, 67);
                }
                case 9 -> gem(false);
                case 10 -> gem(true);
                case 11 -> { diamond(50, 50, 36, false); diamond(50, 50, 13, true); }
                case 12 -> {
                    g.setStroke(new BasicStroke(7));
                    for (int y = -25; y < 150; y += 50) for (int x = -25; x < 150; x += 50) {
                        diamond(x, y, 24, false); diamond(x, y, 9, false);
                    }
                }
                case 13 -> {
                    g.draw(new Ellipse2D.Double(15, 15, 70, 70));
                    star(50, 50, 32, 9); diamond(50, 50, 10, false);
                }
                case 14 -> g.fill(new RoundRectangle2D.Double(2, 34, 96, 32, 32, 32));
                case 15 -> g.fill(new Ellipse2D.Double(4, 4, 92, 92));
            }
            g.dispose();
        }
        var output = Path.of(args[0]); Files.createDirectories(output.getParent());
        ImageIO.write(image, "png", output.toFile());
    }
}
