package android.content;

import android.media.AudioManager;
import java.io.File;

public class Context {
  public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(); }
  public final AudioManager music = new AudioManager();
  public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) { return null; }
  public void unregisterReceiver(BroadcastReceiver receiver) {}
  public Context getApplicationContext() { return this; }
  public File getFilesDir() { return new File("."); }
  public Object getSystemService(String name) { return "audio".equals(name) ? music : null; }
}
