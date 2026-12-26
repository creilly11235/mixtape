package app.mixtape.y1;

import android.view.KeyEvent;
import app.mixtape.y1.Y1Keys;

/** Single presses shared by the device and simulator. */
final class Controls {
  enum Press {
    UP(-1), DOWN(1), LEFT(-1), RIGHT(1), PREVIOUS(-1), NEXT(1),
    CENTER(0), PLAY(0), MENU(0), OTHER(0), IGNORED(0);

    final int direction;

    Press(int direction) { this.direction = direction; }

    boolean wheel() { return this == UP || this == DOWN; }

    // Run on key-down, before Android defers a short press until release.
    Press accept(Player player) {
      if (player.selector.visible()) {
        // Keep Play independent of a switch offer or an automatic retry.
        if (this == PLAY && (!player.routes.visible() || player.routes.reconnecting())) return PLAY;
        if (direction != 0) return direction < 0 ? UP : DOWN;
        return this == PLAY ? CENTER : this;
      }
      if (player.screen == Player.PLAYBACK && (wheel() || this == LEFT || this == RIGHT))
        return IGNORED;
      player.dismissBatteryWarning();
      if (player.screen == Player.SETTINGS || player.screen == Player.BLUETOOTH) {
        if (direction != 0) return direction < 0 ? UP : DOWN;
        if (this == PLAY) return CENTER;
      }
      // Plain left/right browse like Previous/Next. Rotations stay wheel steps.
      if (this == LEFT) return PREVIOUS;
      if (this == RIGHT) return NEXT;
      return this;
    }
  }

  private Controls() {}

  static Press key(int key, int scan) {
    int direction = Y1Keys.wheel(key, scan);
    if (direction != 0) return direction < 0 ? Press.UP : Press.DOWN;
    switch (key) {
      case KeyEvent.KEYCODE_DPAD_LEFT: return Press.LEFT;
      case KeyEvent.KEYCODE_DPAD_RIGHT: return Press.RIGHT;
      case KeyEvent.KEYCODE_DPAD_CENTER:
      case KeyEvent.KEYCODE_ENTER: return Press.CENTER;
      case KeyEvent.KEYCODE_MENU:
      case Y1Keys.BACK: return Press.MENU;
      case Y1Keys.PREVIOUS: return Press.PREVIOUS;
      case Y1Keys.NEXT: return Press.NEXT;
      case Y1Keys.PLAY: return Press.PLAY;
      default: return Press.OTHER;
    }
  }
}
