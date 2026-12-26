package android.view;

public final class KeyEvent implements android.os.Parcelable {
  private int action, key, repeat;

  public KeyEvent(int action, int key, int repeat) {
    this(0, false);
    this.action = action;
    this.key = key;
    this.repeat = repeat;
  }

  public int getAction() { return action; }
  public int getKeyCode() { return key; }
  public int describeContents() { return 0; }
  public void writeToParcel(android.os.Parcel parcel, int flags) { throw new UnsupportedOperationException(); }

  private final int scan;
  private final boolean canceled;

  public KeyEvent(int scan, boolean canceled) {
    this.scan = scan;
    this.canceled = canceled;
  }

  public int getScanCode() { return scan; }
  public boolean isCanceled() { return canceled; }
  public int getRepeatCount() { return repeat; }
}
