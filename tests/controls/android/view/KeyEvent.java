package android.view;

public final class KeyEvent {
  private final int scan;
  private final boolean canceled;

  public KeyEvent(int scan, boolean canceled) {
    this.scan = scan;
    this.canceled = canceled;
  }

  public int getScanCode() { return scan; }
  public boolean isCanceled() { return canceled; }
  public int getRepeatCount() { return 0; }
}
