package android.text;
public class TextUtils {
  public enum TruncateAt { END }
  public static CharSequence ellipsize(CharSequence s, TextPaint p, float w, TruncateAt t) {
    String v = s.toString();
    if (p.measureText(v) <= w)
      return v;
    int n = p.breakText(v, true, Math.max(0, w - p.measureText("…")), null);
    return v.substring(0, n) + "…";
  }
}
