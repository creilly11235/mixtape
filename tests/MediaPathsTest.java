import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import app.mixtape.y1.MediaPaths;

public final class MediaPathsTest {
  public static void main(String[] args) throws Exception {
    String path = "Example Folder?/Cafe\u0301?.mp3";
    String expected = "Example Folder\uff1f/Caf\u00e9\uff1f.mp3";
    if (!expected.equals(MediaPaths.preferred(path))) throw new AssertionError("FAT-safe NFC mapping");
    File root = Files.createTempDirectory("mixtape-path-test").toFile();
    try {
      File old = new File(root, path); old.getParentFile().mkdirs(); old.createNewFile();
      if (!MediaPaths.resolve(root, path).equals(old.getCanonicalFile())) throw new AssertionError("original fallback");
      File safe = new File(root, expected); safe.getParentFile().mkdirs(); safe.createNewFile();
      if (!MediaPaths.resolve(root, path).equals(safe.getCanonicalFile())) throw new AssertionError("preferred spelling");
      try { MediaPaths.resolve(root, "../outside"); throw new AssertionError("path traversal"); }
      catch (IOException expectedError) {}
      safe.delete(); safe.getParentFile().delete(); old.delete(); old.getParentFile().delete();
    } finally { root.delete(); }
    System.out.println("MediaPaths tests passed");
  }
}
