package app.mixtape.y1;

import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.media.AudioManager;
import java.lang.reflect.Method;

/** Conservative API 17 media-output check. Disconnect events mask stale AudioManager reads. */
public final class HeadphoneRoute {
  private static volatile boolean wiredBlocked;
  private static volatile boolean bluetoothBlocked;
  private static volatile int lastPrivateMask;
  private static int noisyMask;
  private static long noisyAt;
  private static boolean wiredDisconnectedEvent, bluetoothDisconnectedEvent;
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
      try {
        // The Y1's API 17 framework exposes this hidden AudioManager query.
        Object value = DEVICE_MASK_METHOD == null ? null
            : DEVICE_MASK_METHOD.invoke(manager, AudioManager.STREAM_MUSIC);
        if (!(value instanceof Integer)) return false;
        return observeRoute(manager.isWiredHeadsetOn(), manager.isBluetoothA2dpOn(),
            ((Integer) value).intValue());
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

  static void noteWired(boolean connected) {
    if (!connected) { wiredBlocked = true; wiredDisconnectedEvent = true; }
    else if (wiredDisconnectedEvent) { wiredBlocked = false; wiredDisconnectedEvent = false; noisyMask &= ~0xc; }
  }
  static void noteBluetooth(boolean connected) {
    if (!connected) { bluetoothBlocked = true; bluetoothDisconnectedEvent = true; }
    else if (bluetoothDisconnectedEvent) { bluetoothBlocked = false; bluetoothDisconnectedEvent = false; noisyMask &= ~0x380; }
  }
  static void noteNoisy() { noteNoisyAt(android.os.SystemClock.elapsedRealtime()); }
  static void noteNoisyAt(long now) {
    noisyMask = lastPrivateMask == 0 ? 0x38c : lastPrivateMask;
    noisyAt = now;
  }

  static boolean observeRoute(boolean wired, boolean bluetooth, int mask) {
    if ((mask & 0xc) == 0) { wiredBlocked = false; noisyMask &= ~0xc; }
    if ((mask & 0x380) == 0) { bluetoothBlocked = false; noisyMask &= ~0x380; }
    boolean valid = privateRoute(wired && !wiredBlocked && (noisyMask & 0xc) == 0,
        bluetooth && !bluetoothBlocked && (noisyMask & 0x380) == 0, mask);
    if (valid) lastPrivateMask = mask;
    return valid;
  }

  static boolean clearNoisyBluetooth(long now, boolean profileConnected, boolean a2dp, int mask) {
    if (now - noisyAt < 2000 || now < noisyAt || bluetoothBlocked || !profileConnected || !a2dp
        || (mask & 0x380) == 0 || (mask & ~0x380) != 0) return false;
    noisyMask &= ~0x380;
    return true;
  }

  static void reconcileExplicitPlay(Context context) {
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
      if (manager == null || adapter == null || DEVICE_MASK_METHOD == null) return;
      Object mask = DEVICE_MASK_METHOD.invoke(manager, AudioManager.STREAM_MUSIC);
      if (mask instanceof Integer) clearNoisyBluetooth(android.os.SystemClock.elapsedRealtime(),
          adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED,
          manager.isBluetoothA2dpOn(), ((Integer) mask).intValue());
    } catch (Exception ignored) { }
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

  // The status icon tracks the audio profile even while paused. It never authorizes playback.
  static boolean showBluetooth(boolean radioOn, int a2dpState) {
    return radioOn && a2dpState == BluetoothProfile.STATE_CONNECTED;
  }

  static boolean bluetoothLoss(int previous, int current) {
    return previous == BluetoothProfile.STATE_CONNECTED && (current == BluetoothProfile.STATE_DISCONNECTING || current == BluetoothProfile.STATE_DISCONNECTED);
  }
}
