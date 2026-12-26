package app.mixtape.y1;

import java.awt.*;
import java.awt.image.BufferedImage;

/** Illustrative Android surfaces, independent of the app Canvas. */
final class Overlay {
  static void paint(BufferedImage image, Installer i) {
    if (!i.modal() && i.message.isEmpty()) return;
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setFont(new Font("SansSerif", Font.PLAIN, 19));
    Color blue = new Color(0x34b5e5);
    if (i.modal()) {
      g.setColor(new Color(0x191919));
      g.fillRect(0, 0, 480, 360);
      if (i.phase.equals("dialog")) {
        g.setColor(new Color(0x303030));
        g.fillRect(42, 77, 396, 206);
        g.setColor(blue);
        g.drawString("Installed to", 62, 114);
        g.fillRect(42, 129, 396, 2);
        if (i.picker()) {
          for (int row = Installer.PHONE; row <= Installer.STORAGE_CARD; row++) {
            int y = 133 + 50 * row;
            if (row == i.focus) {
              g.setColor(new Color(0x24657c));
              g.fillRect(42, y, 396, 50);
            }
            g.setColor(Color.WHITE);
            g.drawString(Installer.locationName(row), 65, y + 32);
            g.drawOval(383, y + 16, 18, 18);
            if (row == i.location) g.fillOval(388, y + 21, 9, 9);
          }
        }
        g.setColor(new Color(i.focus == Installer.OK ? 0x24657c : 0x454545));
        g.fillRect(42, 234, 396, 49);
        g.setColor(Color.WHITE);
        g.drawString("OK", 226, 265);
      } else {
        g.setColor(Color.WHITE);
        g.drawString("Installing…", 185, 165);
        g.setColor(blue);
        g.fillRect(68, 189, 344, 4);
      }
    } else {
      g.setColor(new Color(0xed202020, true));
      g.fillRoundRect(15, 292, 450, 52, 15, 15);
      g.setColor(Color.WHITE);
      g.setFont(g.getFont().deriveFont(16f));
      g.drawString(i.message, 240 - g.getFontMetrics().stringWidth(i.message) / 2, 324);
    }
    g.dispose();
  }
}
