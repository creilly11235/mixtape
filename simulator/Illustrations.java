import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Compare actual player drawings without including platform-dependent text or status glyphs. */
class Illustrations {
  public static void main(String[] args) throws Exception {
    int homes = Integer.parseInt(args[0]);
    int frames = args.length - 1;
    File shots = new File(args[1]).getParentFile();
    int tile = 210, columns = 4;
    int rows = (frames + columns - 1) / columns;
    BufferedImage sheet = new BufferedImage(columns * tile, rows * tile, BufferedImage.TYPE_INT_RGB);
    var g = sheet.createGraphics();
    try {
      for (int i = 0; i < frames; i++) {
        var frame = ImageIO.read(new File(args[i + 1]));
        int x = i % columns * tile, y = i / columns * tile;
        if (i == frames - 1) {
          // The selected Saved devices icon sits at (48, 88). Keep text outside the crop.
          g.setColor(new java.awt.Color(frame.getRGB(18, 88)));
          g.fillRect(x, y, tile, tile);
          g.drawImage(frame.getSubimage(20, 60, 56, 56), x + 77, y + 77, null);
          continue;
        }
        // Categories start at 92 - 43. Home headphones are centered at 155.
        int top = i < homes ? (i == homes - 1 ? 50 : 49) : 81;
        int inset = i < homes ? 0 : 22;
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
          throw new AssertionError("Artwork changed in tile " + (columns * (y / tile) + x / tile)
              + ". Compare " + candidate + " with simulator/illustrations.png per docs/illustrations.md");
  }
}
