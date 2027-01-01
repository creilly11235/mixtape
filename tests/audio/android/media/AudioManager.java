package android.media;

public class AudioManager {
  public int index, max = 10, mask, writes;

  public boolean locked, denied, unavailable;

  public interface OnAudioFocusChangeListener { void onAudioFocusChange(int change); }
  public OnAudioFocusChangeListener focus;
  public boolean denyFocus;
  public int requestAudioFocus(OnAudioFocusChangeListener listener, int stream, int request) {
    music(stream);
    if (denyFocus) return 0;
    focus = listener;
    return 1;
  }

  public int abandonAudioFocus(OnAudioFocusChangeListener listener) {
    if (listener == focus) focus = null;
    return 1;
  }

  public boolean registered;
  public void registerMediaButtonEventReceiver(android.content.ComponentName name) { registered = true; }
  public void unregisterMediaButtonEventReceiver(android.content.ComponentName name) { registered = false; }

  private void music(int stream) {
    if (stream != 3) throw new AssertionError("changed a non-media stream");
  }

  public int getDevicesForStream(int stream) { music(stream); return mask; }
  public boolean isWiredHeadsetOn() { return mask == 8; }
  public boolean isBluetoothA2dpOn() { return mask == 128; }
  public Runnable onRead, onWrite;
  public int getStreamVolume(int stream) {
    music(stream);
    int sample = index;
    if (onRead != null) onRead.run();
    return sample;
  }
  public int getStreamMaxVolume(int stream) { music(stream); return max; }
  public void setStreamVolume(int stream, int value, int flags) {
    music(stream);
    writes++;
    if (denied) throw new SecurityException();
    if (unavailable) throw new IllegalStateException();
    if (!locked) index = value;
    if (onWrite != null) onWrite.run();
  }
}
