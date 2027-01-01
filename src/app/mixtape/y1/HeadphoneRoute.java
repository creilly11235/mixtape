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
  private static final int SPEAKER_MASK = 2;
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

  interface Identity { String connectedKey(); }

  // An A2DP mask alone does not identify a device. Only accept a unique live profile.
  static String key(Context context, Identity identity) {
    return key(output(context), identity);
  }

  static String key(MediaRoute.Output route, Identity identity) {
    return key(route, identity, exclusiveSpeaker);
  }

  private static String key(MediaRoute.Output route, Identity identity, boolean speaker) {
    if (route == MediaRoute.Output.WIRED) return "aux";
    if (route == MediaRoute.Output.BLUETOOTH && identity != null) return identity.connectedKey();
    return speaker ? "speaker" : "";
  }

  private static boolean exclusiveSpeaker, plugged;
  static String jackState = "Unknown", bluetoothState = "Unknown";
  static boolean plugged() { return plugged; }

  public static boolean connected(Context context) {
    return output(context) != MediaRoute.Output.NONE;
  }

  static boolean mixerMatches(AudioManager manager, Identity identity, String expected) {
    if (manager == null || DEVICE_MASK_METHOD == null) return false;
    try {
      int mask = (Integer) DEVICE_MASK_METHOD.invoke(manager, AudioManager.STREAM_MUSIC);
      MediaRoute.Output route = state.current(manager.isWiredHeadsetOn(), manager.isBluetoothA2dpOn(), mask);
      return expected.equals(key(route, identity, mask == SPEAKER_MASK));
    } catch (Exception unavailable) {
      return false;
    }
  }

  static MediaRoute.Output output(Context context) {
    exclusiveSpeaker = plugged = false;
    jackState = bluetoothState = "Unknown";
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      if (manager == null || DEVICE_MASK_METHOD == null) return MediaRoute.Output.NONE;
      Object value = DEVICE_MASK_METHOD.invoke(manager, AudioManager.STREAM_MUSIC);
      if (!(value instanceof Integer)) return MediaRoute.Output.NONE;
      int mask = (Integer) value;
      boolean wired = manager.isWiredHeadsetOn();
      plugged = wired;
      jackState = wired ? "Plugged" : "Unplugged";
      long now = SystemClock.elapsedRealtime();
      if (state.needsWiredCheck(now)) {
        Intent plug = context.registerReceiver(null, new IntentFilter(Intent.ACTION_HEADSET_PLUG));
        int status = plug == null ? -1 : plug.getIntExtra("state", -1);
        if (status == 0 || status == 1) state.reconcileWired(now, status == 1, wired, mask);
      }
      boolean a2dp = manager.isBluetoothA2dpOn();
      bluetoothState = a2dp ? "On" : "Off";
      MediaRoute.Output route = state.observe(wired, a2dp, mask);
      exclusiveSpeaker = mask == SPEAKER_MASK;
      return route;
    } catch (Exception unavailable) {
      return MediaRoute.Output.NONE;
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

  static boolean bluetoothLoss(int previous, int current) {
    return previous == BluetoothProfile.STATE_CONNECTED && (current == BluetoothProfile.STATE_DISCONNECTING || current == BluetoothProfile.STATE_DISCONNECTED);
  }
}
