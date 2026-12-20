package org.rockbox.kids;

import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.media.AudioManager;
import java.lang.reflect.Method;

/** Conservative API 17 media-output check. Disconnect events mask stale AudioManager reads. */
public final class HeadphoneRoute {
  private static volatile boolean wiredBlocked;
  private static volatile boolean bluetoothBlocked;
  private static volatile long lastLossMs;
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
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      if (manager == null) return false;
      boolean wired = !wiredBlocked && manager.isWiredHeadsetOn();
      boolean bluetooth = !bluetoothBlocked && manager.isBluetoothA2dpOn();
      try {
        // The Y1's API 17 framework exposes this hidden AudioManager query.
        Object value = DEVICE_MASK_METHOD == null ? null
            : DEVICE_MASK_METHOD.invoke(manager, AudioManager.STREAM_MUSIC);
        return routeQueryResult(wired, bluetooth, value instanceof Integer ? (Integer) value : null);
      } catch (Exception unavailable) {
        // Route ambiguity must not expose audio through the speaker.
      }
      return false;
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  static boolean wiredConnected(Context context) {
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      return manager != null && !wiredBlocked && manager.isWiredHeadsetOn();
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  static void noteWired(boolean connected) { wiredBlocked = !connected; if (!connected) lastLossMs = android.os.SystemClock.elapsedRealtime(); }
  static void noteBluetooth(boolean connected) { bluetoothBlocked = !connected; if (!connected) lastLossMs = android.os.SystemClock.elapsedRealtime(); }
  static void noteNoisy() { wiredBlocked = true; bluetoothBlocked = true; lastLossMs = android.os.SystemClock.elapsedRealtime(); }
  static void resetForActivity() {
    // Keep a recent disconnect latched while framework route state catches up.
    if (android.os.SystemClock.elapsedRealtime() - lastLossMs > 5000) {
      wiredBlocked = false;
      bluetoothBlocked = false;
    }
  }

  /** Pure transition checks can be exercised without audio hardware. */
  static boolean routeQueryResult(boolean wired, boolean bluetooth, Integer mask) {
    return mask != null && privateRoute(wired, bluetooth, mask.intValue());
  }

  static boolean privateRoute(boolean wired, boolean bluetooth, int mask) {
    // Android 4.2.2 AudioSystem: wired headset 0x4, wired headphones 0x8,
    // Bluetooth A2DP 0x80, headphones 0x100, speaker 0x200. Speaker 0x2
    // and every unrecognized flag are refused, even with a private route.
    int allowed = 0x4 | 0x8 | 0x80 | 0x100 | 0x200;
    if ((mask & ~allowed) != 0) return false; // Unknown or speaker routing is ambiguous.
    return (wired && (mask & (0x4 | 0x8)) != 0)
        || (bluetooth && (mask & (0x80 | 0x100 | 0x200)) != 0);
  }


  static boolean wiredLoss(int state, boolean wasConnected, boolean initialSticky) {
    return !initialSticky && state == 0 && wasConnected;
  }

  static boolean bluetoothLoss(int previous, int current) {
    return previous == BluetoothProfile.STATE_CONNECTED && (current == BluetoothProfile.STATE_DISCONNECTING || current == BluetoothProfile.STATE_DISCONNECTED);
  }
}
