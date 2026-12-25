package app.mixtape.y1;

import android.view.KeyEvent;

/**
 * Key layout adapted from RockboxFramebuffer.java, copyright (C) 2010 Thomas Martitz.
 * Licensed under the GNU General Public License, version 2 or any later version.
 */
public final class Y1Keys {
  public static final int PLAY = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
  public static final int SCROLL_BACK = KeyEvent.KEYCODE_MEDIA_PLAY;
  public static final int SCROLL_FORWARD = KeyEvent.KEYCODE_MEDIA_PAUSE;
  public static final int NEXT = KeyEvent.KEYCODE_MEDIA_NEXT;
  public static final int PREVIOUS = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
  public static final int BACK = KeyEvent.KEYCODE_BACK;

  private Y1Keys() {}

  // Stock firmware can report directional wheel motion with Linux scan codes.
  public static int wheel(int key, int scan) {
    if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
      if (scan == 103) return -1;
      if (scan == 108) return 1;
    }
    return wheel(key);
  }

  public static int wheel(int key) {
    if (key == SCROLL_BACK || key == KeyEvent.KEYCODE_DPAD_UP) return -1;
    if (key == SCROLL_FORWARD || key == KeyEvent.KEYCODE_DPAD_DOWN) return 1;
    return 0;
  }
}
