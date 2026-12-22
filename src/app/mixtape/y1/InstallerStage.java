package app.mixtape.y1;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

// The source is FAT32 and dataDir is trusted private app storage.
// Canonical checks reject detectable links; they do not prevent hostile races.
final class InstallerStage {
  private static final String PREFIX = "installer-stage-";
  private static final String NAME = "update.apk";
  private static final long MAX_SIZE = 256L * 1024 * 1024;

  private static boolean plain(File file) throws IOException {
    return file.getAbsoluteFile().equals(file.getCanonicalFile());
  }

  private static MessageDigest digest() throws IOException {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IOException(e);
    }
  }

  static File copy(File dataDir, File source, byte[] expectedSha256,
      long expectedSize) throws IOException {
    if (expectedSha256 == null || expectedSha256.length != 32
        || expectedSize <= 0 || expectedSize > MAX_SIZE
        || !dataDir.isDirectory() || !plain(dataDir)
        || !source.isFile() || !plain(source) || source.length() != expectedSize) {
      throw new IOException("Invalid source");
    }
    if (dataDir.getUsableSpace() < expectedSize) {
      throw new IOException("Insufficient storage");
    }

    File dir = new File(dataDir, PREFIX + UUID.randomUUID().toString());
    if (!dir.mkdir()) throw new IOException("Cannot create stage");
    File target = new File(dir, NAME);
    boolean complete = false;
    try {
      secureDirectory(dir);
      copyBytes(source, target, expectedSize);
      verify(target, expectedSha256, expectedSize);
      expose(dir, target);
      complete = true;
      return target;
    } finally {
      if (!complete) discard(target);
    }
  }

  private static void secureDirectory(File dir) throws IOException {
    if (!dir.setReadable(false, false) || !dir.setWritable(false, false)
        || !dir.setExecutable(false, false) || !dir.setReadable(true, true)
        || !dir.setWritable(true, true) || !dir.setExecutable(true, true)) {
      throw new IOException("Cannot secure stage");
    }
  }

  private static void copyBytes(File source, File target, long expectedSize)
      throws IOException {
    FileInputStream in = new FileInputStream(source);
    try {
      FileOutputStream out = new FileOutputStream(target);
      try {
        byte[] buffer = new byte[32768];
        long count = 0;
        while (true) {
          if (Thread.currentThread().isInterrupted()) {
            throw new IOException("Interrupted");
          }
          int n = in.read(buffer);
          if (n == -1) break;
          count += n;
          if (count > expectedSize) throw new IOException("Source grew");
          out.write(buffer, 0, n);
        }
        if (count != expectedSize) throw new IOException("Source truncated");
        out.getFD().sync();
      } finally {
        out.close();
      }
    } finally {
      in.close();
    }
  }

  private static void verify(File target, byte[] expectedSha256, long expectedSize)
      throws IOException {
    MessageDigest md = digest();
    long count = 0;
    FileInputStream check = new FileInputStream(target);
    try {
      byte[] buffer = new byte[32768];
      int n;
      while ((n = check.read(buffer)) != -1) {
        md.update(buffer, 0, n);
        count += n;
      }
    } finally {
      check.close();
    }
    if (count != expectedSize || !MessageDigest.isEqual(md.digest(), expectedSha256)) {
      throw new IOException("Digest mismatch");
    }
  }

  private static void expose(File dir, File target) throws IOException {
    if (!target.setWritable(false, false) || !target.setExecutable(false, false)
        || !target.setReadable(true, false) || !dir.setReadable(false, false)
        || !dir.setReadable(true, true) || !dir.setExecutable(true, false)) {
      throw new IOException("Cannot expose stage");
    }
  }

  static void discard(File staged) {
    try {
      File dir = staged.getParentFile();
      if (dir == null || !NAME.equals(staged.getName()) || !validName(dir.getName())
          || !plain(dir) || (staged.exists() && !plain(staged))) return;
      if (staged.exists() && (!staged.isFile() || !staged.delete())) return;
      dir.delete();
    } catch (IOException ignored) {
      // Preserve anything that cannot be safely identified.
    }
  }

  private static boolean validName(String name) {
    if (!name.startsWith(PREFIX)) return false;
    try {
      String suffix = name.substring(PREFIX.length());
      return UUID.fromString(suffix).toString().equals(suffix);
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  static void cleanup(File dataDir, long olderThanMillis) {
    try {
      if (!dataDir.isDirectory() || !plain(dataDir)) return;
      File[] dirs = dataDir.listFiles();
      if (dirs == null) return;
      for (File dir : dirs) {
        if (!validName(dir.getName()) || !dir.isDirectory() || !plain(dir)
            || dir.lastModified() >= olderThanMillis) continue;
        File[] files = dir.listFiles();
        if (files == null || files.length > 1
            || (files.length == 1 && !NAME.equals(files[0].getName()))) continue;
        discard(new File(dir, NAME));
      }
    } catch (IOException ignored) {
      // Leave unidentifiable entries untouched.
    }
  }
}
