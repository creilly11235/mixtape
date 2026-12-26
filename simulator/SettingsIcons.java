import java.io.File;
import javax.imageio.ImageIO;

/** Each category has a navy glyph on a colored tile, regardless of focus or profile. */
class SettingsIcons {
  public static void main(String[] files) throws Exception {
    for (String file : files) {
      var frame = ImageIO.read(new File(file));
      for (int y = 91; y <= 313; y += 74) {
        int ink = 0;
        for (int x = 34; x <= 64; x++) {
          for (int j = y - 15; j <= y + 15; j++) {
            int rgb = frame.getRGB(x, j);
            if (((rgb >> 16) & 255) < 65 && ((rgb >> 8) & 255) < 80) ink++;
          }
        }
        if (ink < 90 || ink > 400)
          throw new AssertionError(file + ": unexpected icon weight at row center " + y + ": " + ink);
      }
    }
  }
}
