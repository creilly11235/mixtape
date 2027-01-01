import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** The announcement bubble is separate from the persistent route beside the battery. */
class SpeechIndicator {
  static int[] region(BufferedImage frame, int x, int width) {
    return frame.getRGB(x, 6, width, 32, null, 0, width);
  }

  public static void main(String[] files) throws Exception {
    var title = ImageIO.read(new File(files[0]));
    var media = ImageIO.read(new File(files[1]));
    var warning = ImageIO.read(new File(files[2]));
    var night = ImageIO.read(new File(files[3]));
    if (!Arrays.equals(region(title, 270, 150), region(media, 270, 150)))
      throw new AssertionError("Track count or route changed after speech");
    if (Arrays.stream(region(media, 392, 28)).distinct().count() == 1)
      throw new AssertionError("Missing route icon");
    if (Arrays.stream(region(media, 230, 36)).distinct().count() != 1)
      throw new AssertionError("Speech indicator remained after the title");
    for (var frame : new BufferedImage[] {title, warning, night}) {
      // A horizontal cut through the bubble crosses two edges and three dots.
      int backgroundRed = (frame.getRGB(230, 20) >> 16) & 255;
      int runs = 0;
      boolean previous = false;
      for (int x = 230; x < 266; x++) {
        int red = (frame.getRGB(x, 20) >> 16) & 255;
        boolean ink = Math.abs(red - backgroundRed) > 100;
        if (ink && !previous) runs++;
        previous = ink;
      }
      if (runs != 5) throw new AssertionError("Expected a speech bubble with three dots");
    }
  }
}
