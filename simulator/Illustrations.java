import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Compare actual player drawings without including platform-dependent text or status glyphs. */
class Illustrations {
  public static void main(String[] args) throws Exception {
    File shots = new File(args[0]);
    int tile = 210;
    BufferedImage sheet = new BufferedImage(4 * tile, 3 * tile, BufferedImage.TYPE_INT_RGB);
    var g = sheet.createGraphics();
    try {
      for (int i = 0; i < 12; i++) {
        var frame = ImageIO.read(new File(shots, "art" + i + ".png"));
        int x = i % 4 * tile, y = i / 4 * tile;
        int top = i < 5 ? 50 : 81;
        int inset = i < 5 ? 0 : 22;
        g.setColor(new java.awt.Color(frame.getRGB(5, 75)));
        g.fillRect(x, y, tile, tile);
        int size = tile - 2 * inset;
        g.drawImage(frame.getSubimage(135 + inset, top, size, size), x + inset, y + inset, null);
      }
    } finally {
      g.dispose();
    }
    File candidate = new File(shots, "illustrations.png");
    ImageIO.write(sheet, "png", candidate);
    var baseline = ImageIO.read(new File("illustrations.png"));
    if (sheet.getWidth() != baseline.getWidth() || sheet.getHeight() != baseline.getHeight())
      throw new AssertionError("Illustration sheet size changed");
    for (int y = 0; y < sheet.getHeight(); y++)
      for (int x = 0; x < sheet.getWidth(); x++)
        if (sheet.getRGB(x, y) != baseline.getRGB(x, y))
          throw new AssertionError("Artwork changed in tile " + (4 * (y / tile) + x / tile)
              + ". Compare " + candidate + " with simulator/illustrations.png per docs/illustrations.md");
  }
}
