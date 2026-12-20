package org.rockbox.kids;

import java.io.File;
import java.io.IOException;
import java.text.Normalizer;

/** FAT-safe path spelling; catalog identity and display text remain unchanged. */
public final class MediaPaths {
  private MediaPaths() {}

  public static String preferred(String path) {
    return Normalizer.normalize(path, Normalizer.Form.NFC).replace('?', '\uff1f');
  }

  private static File checked(File root, String path) throws IOException {
    File file = new File(root, path).getCanonicalFile();
    if (!file.getPath().startsWith(root.getCanonicalPath() + File.separator))
      throw new IOException("Invalid media path");
    return file;
  }

  public static File resolve(File root, String path) throws IOException {
    File safe = checked(root, preferred(path));
    return safe.isFile() ? safe : checked(root, path);
  }
}
