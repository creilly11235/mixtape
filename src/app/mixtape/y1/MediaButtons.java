package app.mixtape.y1;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.view.KeyEvent;

/** API 17 accessory broadcasts are separate from the Y1's foreground wheel key events. */
public final class MediaButtons extends BroadcastReceiver {
  interface Listener { void accept(Player.Command command); }

  // All callbacks run on the main thread. Keep the live player registered across screen sleep.
  private static Listener current;

  static void listen(Context context, Listener listener) {
    AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    if (manager == null) return;
    manager.registerMediaButtonEventReceiver(new ComponentName(context, MediaButtons.class));
    current = listener;
  }

  static void release(Context context, Listener listener) {
    if (current != listener) return;
    current = null;
    AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    if (manager != null)
      manager.unregisterMediaButtonEventReceiver(new ComponentName(context, MediaButtons.class));
  }

  @Override public void onReceive(Context context, Intent intent) {
    if (current == null || !Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) return;
    KeyEvent event = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
    if (event == null || event.getAction() != KeyEvent.ACTION_DOWN
        || event.getRepeatCount() != 0 || event.isCanceled()) return;
    switch (event.getKeyCode()) {
      case KeyEvent.KEYCODE_MEDIA_PLAY: current.accept(Player.Command.PLAY); break;
      case KeyEvent.KEYCODE_MEDIA_STOP:
      case KeyEvent.KEYCODE_MEDIA_PAUSE: current.accept(Player.Command.PAUSE); break;
      case KeyEvent.KEYCODE_HEADSETHOOK:
      case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: current.accept(Player.Command.TOGGLE); break;
      case KeyEvent.KEYCODE_MEDIA_NEXT: current.accept(Player.Command.NEXT); break;
      case KeyEvent.KEYCODE_MEDIA_PREVIOUS: current.accept(Player.Command.PREVIOUS); break;
    }
  }
}
