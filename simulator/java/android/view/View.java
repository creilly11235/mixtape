package android.view;
public class View {
  public static final int LAYER_TYPE_SOFTWARE = 1, VISIBLE = 0;
  public int getWindowVisibility() {
    return VISIBLE;
  }
  private android.content.Context context;
  public View(android.content.Context c) {
    context = c;
  }
  public android.content.Context getContext() {
    return context;
  }
  public int getWidth() {
    return 480;
  }
  public int getHeight() {
    return 360;
  }
  public void setLayerType(int t, Object p) {}
  public void invalidate() {}
  public void removeCallbacks(Runnable r) {}
  public boolean postDelayed(Runnable r, long d) {
    return true;
  }
  public boolean post(Runnable r) {
    r.run();
    return true;
  }
  protected void onAttachedToWindow() {}
  protected void onDetachedFromWindow() {}
  protected void onDraw(android.graphics.Canvas c) {}
  public void draw(android.graphics.Canvas c) {
    onDraw(c);
  }
}
