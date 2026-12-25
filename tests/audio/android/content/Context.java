package android.content;

import android.media.AudioManager;
import java.io.File;

public class Context {
  public final AudioManager music = new AudioManager();
  public Context getApplicationContext() { return this; }
  public File getFilesDir() { return new File("."); }
  public Object getSystemService(String name) { return "audio".equals(name) ? music : null; }
}
