package android.graphics;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
public class Paint {
  public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2;
  public enum Style { FILL, STROKE }
  public enum Cap { ROUND }
  public enum Join { ROUND }
  public enum Align { LEFT, CENTER, RIGHT }
  int color = 0xff000000, alpha = 255;
  float width = 1, size = 12;
  Style style = Style.FILL;
  Align align = Align.LEFT;
  public Paint() {}
  public Paint(int flags) {}
  public void set(Paint p) {
    color = p.color;
    alpha = p.alpha;
    width = p.width;
    size = p.size;
    style = p.style;
    align = p.align;
  }
  public void setColor(int c) {
    color = c;
    alpha = (c >>> 24);
  }
  public void setAlpha(int a) {
    alpha = a;
  }
  public void setStyle(Style s) {
    style = s;
  }
  public void setStrokeWidth(float w) {
    width = w;
  }
  public void setStrokeCap(Cap c) {}
  public void setStrokeJoin(Join j) {}
  public void setTypeface(Typeface t) {}
  public void setTextSize(float s) {
    size = s;
  }
  public void setTextAlign(Align a) {
    align = a;
  }
  Font font() {
    return new Font("SansSerif", Font.BOLD, 1).deriveFont(size);
  }
  public float measureText(String s) {
    return (float) font()
        .getStringBounds(s, new FontRenderContext(new AffineTransform(), true, true))
        .getWidth();
  }
  public int breakText(String s, boolean forward, float max, float[] measured) {
    int i = 0;
    while (i < s.length() && measureText(s.substring(0, i + 1)) <= max) i++;
    if (measured != null)
      measured[0] = measureText(s.substring(0, i));
    return i;
  }
  public static class FontMetrics {
    public float top, bottom, ascent, descent, leading;
  }
  public float getFontMetrics(FontMetrics f) {
    f.top = -size;
    f.ascent = -size * .8f;
    f.descent = size * .2f;
    f.bottom = size * .25f;
    return size;
  }
}
