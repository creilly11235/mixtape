package android.media;

public class AudioManager {
  public int index, max = 10, mask, writes;

  public boolean locked, denied;

  private void music(int stream) {
    if (stream != 3) throw new AssertionError("changed a non-media stream");
  }

  public int getDevicesForStream(int stream) { music(stream); return mask; }
  public boolean isWiredHeadsetOn() { return mask == 8; }
  public boolean isBluetoothA2dpOn() { return mask == 128; }
  public int getStreamVolume(int stream) { music(stream); return index; }
  public int getStreamMaxVolume(int stream) { music(stream); return max; }
  public void setStreamVolume(int stream, int value, int flags) {
    music(stream);
    writes++;
    if (denied) throw new SecurityException();
    if (!locked) index = value;
  }
}
