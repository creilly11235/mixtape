package app.mixtape.y1;

import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.SystemClock;
import java.lang.reflect.Method;

/** Conservative API 17 media-output check. Disconnect events mask stale AudioManager reads. */
public final class HeadphoneRoute {
  static final MediaRoute state = new MediaRoute();
  private static final Method DEVICE_MASK_METHOD = deviceMaskMethod();

  private static Method deviceMaskMethod() {
    try {
      return AudioManager.class.getMethod("getDevicesForStream", int.class);
    } catch (Exception unavailable) {
      return null;
    }
  }

  private HeadphoneRoute() {}

  public static boolean connected(Context context) {
    return output(context) != MediaRoute.Output.NONE;
  }

  static MediaRoute.Output output(Context context) {
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      if (manager == null || DEVICE_MASK_METHOD == null) return MediaRoute.Output.NONE;
      Object value = DEVICE_MASK_METHOD.invoke(manager, AudioManager.STREAM_MUSIC);
      if (!(value instanceof Integer)) return MediaRoute.Output.NONE;
      int mask = (Integer) value;
      boolean wired = manager.isWiredHeadsetOn();
      long now = SystemClock.elapsedRealtime();
      if (state.needsWiredCheck(now)) {
        Intent plug = context.registerReceiver(null, new IntentFilter(Intent.ACTION_HEADSET_PLUG));
        int status = plug == null ? -1 : plug.getIntExtra("state", -1);
        if (status == 0 || status == 1) state.reconcileWired(now, status == 1, wired, mask);
      }
      return state.observe(wired, manager.isBluetoothA2dpOn(), mask);
    } catch (Exception unavailable) {
      return MediaRoute.Output.NONE;
    }
  }

  static boolean wiredConnected(Context context) {
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      return manager != null && manager.isWiredHeadsetOn();
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  static void reconcileExplicitPlay(Context context) {
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
      if (manager == null || adapter == null || DEVICE_MASK_METHOD == null) return;
      Object mask = DEVICE_MASK_METHOD.invoke(manager, AudioManager.STREAM_MUSIC);
      if (mask instanceof Integer) state.clearNoisyBluetooth(android.os.SystemClock.elapsedRealtime(),
          adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED,
          manager.isBluetoothA2dpOn(), ((Integer) mask).intValue());
    } catch (Exception ignored) { }
  }

  static boolean wiredLoss(int state, boolean wasConnected, boolean initialSticky) {
    return !initialSticky && state == 0 && wasConnected;
  }

  static boolean bluetoothLoss(int previous, int current) {
    return previous == BluetoothProfile.STATE_CONNECTED && (current == BluetoothProfile.STATE_DISCONNECTING || current == BluetoothProfile.STATE_DISCONNECTED);
  }
}
