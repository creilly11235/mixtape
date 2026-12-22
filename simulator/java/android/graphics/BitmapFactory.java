package android.graphics;
import java.io.*;
import javax.imageio.ImageIO;
public class BitmapFactory {
  public static class Options {
    public boolean inJustDecodeBounds;
    public int outWidth, outHeight, inSampleSize = 1;
  }
  public static Bitmap decodeStream(InputStream s) {
    return decodeStream(s, null, null);
  }
  public static Bitmap decodeStream(InputStream s, Rect r, Options o) {
    try {
      var i = ImageIO.read(s);
      if (i == null)
        return null;
      if (o != null) {
        o.outWidth = i.getWidth();
        o.outHeight = i.getHeight();
        if (o.inJustDecodeBounds)
          return null;
      }
      return new Bitmap(i);
    } catch (Exception e) {
      return null;
    }
  }
  public static Bitmap decodeFile(String p, Options o) {
    try (var s = new FileInputStream(p)) {
      return decodeStream(s, null, o);
    } catch (Exception e) {
      return null;
    }
  }
}
