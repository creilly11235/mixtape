import java.io.File;
import javax.imageio.ImageIO;

/** Inspect the rendered icon column independently of the label fonts and profile colors. */
class SettingsIcons {
  public static void main(String[] files) throws Exception {
    for (String file : files) {
      var frame = ImageIO.read(new File(file));
      for (int y = 80; y <= 263; y += 61) {
        int background = frame.getRGB(38, y);
        int ink = 0;
        for (int x = 39; x < 79; x++) {
          for (int j = y - 24; j <= y + 24; j++) {
            // Ignore antialiased edges. Navy and both light colors differ strongly in red.
            if (Math.abs(red(frame.getRGB(x, j)) - red(background)) < 128) continue;
            if (Math.abs(x - 55) > 11 || Math.abs(j - y) > 11)
              throw new AssertionError(file + ": icon outside box at " + x + "," + j);
            ink++;
          }
        }
        if (ink < 90 || ink > 275)
          throw new AssertionError(file + ": unexpected icon weight at row center " + y + ": " + ink);
      }
    }
  }

  private static int red(int rgb) { return (rgb >> 16) & 255; }
}
