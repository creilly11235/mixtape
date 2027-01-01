import java.io.File;
import javax.imageio.ImageIO;

/** Compare the same screen at a fixed level with and without external power. */
class BatteryIndicator {
  public static void main(String[] files) throws Exception {
    for (int i = 0; i < files.length; i += 2) {
      var off = ImageIO.read(new File(files[i]));
      var on = ImageIO.read(new File(files[i + 1]));
      int yOffset = files[i].endsWith("settings-off.png") ? 5 : 0;
      int contrast = 0;
      for (int y = 0; y < off.getHeight(); y++) {
        for (int x = 0; x < off.getWidth(); x++) {
          int a = off.getRGB(x, y), b = on.getRGB(x, y);
          if (a == b) continue;
          if (x < 432 || x >= 442 || y < 17 + yOffset || y >= 26 + yOffset)
            throw new AssertionError("Change outside battery interior in " + files[i]);
          if (Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) > 75) contrast++;
        }
      }
      if (contrast < 10) throw new AssertionError("Faint or missing bolt in " + files[i]);
      // Samples either side of the bolt should keep showing empty, half and full.
      int background = on.getRGB(460, 21 + yOffset);
      boolean left = on.getRGB(427, 21 + yOffset) != background;
      boolean right = on.getRGB(447, 21 + yOffset) != background;
      int level = new int[] {0, 50, 100}[(i / 2) % 3];
      if (left != (level >= 50) || right != (level == 100))
        throw new AssertionError("Unexpected charge level in " + files[i]);
    }
  }
}
