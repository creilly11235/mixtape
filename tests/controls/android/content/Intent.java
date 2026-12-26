package android.content;

import android.os.Parcelable;

public final class Intent {
  private final String action;
  private final Parcelable event;

  public Intent(String action, Parcelable event) {
    this.action = action;
    this.event = event;
  }

  public String getAction() { return action; }
  public Parcelable getParcelableExtra(String key) {
    return "android.intent.extra.KEY_EVENT".equals(key) ? event : null;
  }
}
