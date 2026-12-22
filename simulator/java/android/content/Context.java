package android.content;
public class Context {
  public static final String POWER_SERVICE = "power";
  public android.content.res.AssetManager getAssets() {
    return new android.content.res.AssetManager();
  }
  public ContentResolver getContentResolver() {
    return new ContentResolver();
  }
  public Object getSystemService(String s) {
    return new android.os.PowerManager();
  }
}
