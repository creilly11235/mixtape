package app.mixtape.y1;

import java.io.*;
import java.nio.file.*;

/** Only the shared UI illustrations are visible to the view. */
public final class Art {
  public static InputStream open(String name) throws IOException {
    return switch (name) {
      case "ui/skate.png", "ui/microphone.png", "ui/headphones-blocked.png", "ui/big-bolt.png",
          "ui/headphones-wired.png", "ui/headphones-wired-small.png" ->
          Files.newInputStream(Path.of("../assets", name));
      case "fixture/night", "fixture/album" -> {
        try (InputStream sprites = open("ui/skate.png")) {
          var sheet = javax.imageio.ImageIO.read(sprites);
          int w = sheet.getWidth() / 3;
          var icon = sheet.getSubimage(name.endsWith("night") ? 2 * w : w, 0, w, sheet.getHeight());
          var bytes = new ByteArrayOutputStream();
          javax.imageio.ImageIO.write(icon, "png", bytes);
          yield new ByteArrayInputStream(bytes.toByteArray());
        }
      }
      default -> throw new FileNotFoundException();
    };
  }
}
