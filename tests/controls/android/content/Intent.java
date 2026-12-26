package android.content;

import android.os.Parcelable;

public final class Intent {
  private final String action;
  private final Parcelable event;

  public Intent(String action, Parcelable event) {
    this.action = action;
    this.event = event;
  }

  private final java.util.Map<String, Integer> extras = new java.util.HashMap<>();
  public Intent putExtra(String key, int value) { extras.put(key, value); return this; }
  public int getIntExtra(String key, int fallback) { return extras.getOrDefault(key, fallback); }

  public String getAction() { return action; }
  public Parcelable getParcelableExtra(String key) {
    return ("android.intent.extra.KEY_EVENT".equals(key) ||
        "android.bluetooth.device.extra.DEVICE".equals(key)) ? event : null;
  }
}
