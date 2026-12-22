package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
public class Canvas {
  Graphics2D g;
  Stack<Graphics2D> stack = new Stack<>();
  public Canvas(BufferedImage i) {
    g = i.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
  }
  void prep(Paint p) {
    g.setColor(new java.awt.Color((p.color & 0xffffff) | (p.alpha << 24), true));
    g.setStroke(new BasicStroke(p.width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    g.setFont(p.font());
  }
  void shape(Shape s, Paint p) {
    prep(p);
    if (p.style == Paint.Style.FILL)
      g.fill(s);
    else
      g.draw(s);
  }
  public int save() {
    stack.push(g);
    g = (Graphics2D) g.create();
    return stack.size();
  }
  public void restoreToCount(int n) {
    while (stack.size() >= n) {
      g.dispose();
      g = stack.pop();
    }
  }
  public void scale(float x, float y) {
    g.scale(x, y);
  }
  public void scale(float x, float y, float px, float py) {
    g.translate(px, py);
    g.scale(x, y);
    g.translate(-px, -py);
  }
  public void translate(float x, float y) {
    g.translate(x, y);
  }
  public void rotate(float d) {
    g.rotate(Math.toRadians(d));
  }
  public void clipRect(float l, float t, float r, float b) {
    g.clip(new Rectangle2D.Float(l, t, r - l, b - t));
  }
  public void drawColor(int c) {
    var old = g.getColor();
    g.setColor(new java.awt.Color(c, true));
    g.fillRect(0, 0, 480, 360);
    g.setColor(old);
  }
  public void drawRect(float l, float t, float r, float b, Paint p) {
    shape(new Rectangle2D.Float(l, t, r - l, b - t), p);
  }
  public void drawRoundRect(RectF r, float x, float y, Paint p) {
    shape(
        new RoundRectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, x * 2, y * 2),
        p);
  }
  public void drawCircle(float x, float y, float r, Paint p) {
    shape(new Ellipse2D.Float(x - r, y - r, r * 2, r * 2), p);
  }
  public void drawLine(float x, float y, float a, float b, Paint p) {
    prep(p);
    g.draw(new Line2D.Float(x, y, a, b));
  }
  public void drawPath(Path path, Paint p) {
    shape(path.p, p);
  }
  public void drawArc(RectF r, float start, float sweep, boolean center, Paint p) {
    shape(new Arc2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, -start, -sweep,
              center ? Arc2D.PIE : Arc2D.OPEN),
        p);
  }
  public void drawText(String s, float x, float y, Paint p) {
    prep(p);
    float w = p.measureText(s);
    g.drawString(s,
        x
            - (p.align == Paint.Align.CENTER       ? w / 2
                    : p.align == Paint.Align.RIGHT ? w
                                                   : 0),
        y);
  }
  public void dispose() {
    while (!stack.empty()) {
      g.dispose();
      g = stack.pop();
    }
    g.dispose();
  }
  public void drawBitmap(Bitmap b, Rect s, RectF d, Paint p) {
    if (s == null) {
      s = new Rect();
      s.set(0, 0, b.getWidth(), b.getHeight());
    }
    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha / 255f));
    g.drawImage(b.image, (int) d.left, (int) d.top, (int) d.right, (int) d.bottom, s.left, s.top,
        s.right, s.bottom, null);
    g.setComposite(AlphaComposite.SrcOver);
  }
}
