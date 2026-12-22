package app.mixtape.y1;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.Set;
import java.util.UUID;

public class InstallerStageTest {
  public static void main(String[] args) throws Exception {
    File tmp = new File(System.getProperty("java.io.tmpdir")).getCanonicalFile();
    File dir = new File(tmp, "stage-test-" + UUID.randomUUID());
    if (!dir.mkdir()) throw new AssertionError();
    File src = new File(dir, "source.apk");
    FileOutputStream out = new FileOutputStream(src);
    out.write(new byte[] {1, 2, 3});
    out.close();
    byte[] hash = MessageDigest.getInstance("SHA-256").digest(new byte[] {1, 2, 3});

    File staged = InstallerStage.copy(dir, src, hash, 3);
    if (!staged.isFile() || staged.length() != 3) throw new AssertionError();
    assertMode(staged, "r--r--r--");
    assertMode(staged.getParentFile(), "rwx--x--x");
    InstallerStage.discard(staged);
    if (staged.exists()) throw new AssertionError();

    expectFailure(dir, src, hash, 2);
    expectFailure(dir, src, new byte[32], 3);
    expectFailure(dir, src, hash, 268435457L);
    File linked = new File(dir, "linked.apk");
    Files.createSymbolicLink(linked.toPath(), src.toPath());
    expectFailure(dir, linked, hash, 3);
    linked.delete();

    File old = InstallerStage.copy(dir, src, hash, 3);
    File foreign = new File(old.getParentFile(), "foreign");
    if (!foreign.createNewFile()) throw new AssertionError();
    old.getParentFile().setLastModified(1);
    InstallerStage.cleanup(dir, System.currentTimeMillis());
    if (!foreign.exists() || !old.exists()) throw new AssertionError();
    foreign.delete();
    old.getParentFile().setLastModified(1);
    InstallerStage.cleanup(dir, System.currentTimeMillis());
    if (old.exists()) throw new AssertionError();

    Thread.currentThread().interrupt();
    try {
      expectFailure(dir, src, hash, 3);
    } finally {
      Thread.interrupted();
    }
    src.delete();
    dir.delete();
  }

  private static void assertMode(File file, String mode) throws IOException {
    Set<PosixFilePermission> actual = Files.getPosixFilePermissions(file.toPath());
    if (!actual.equals(PosixFilePermissions.fromString(mode))) {
      throw new AssertionError(actual);
    }
  }

  private static void expectFailure(File dir, File src, byte[] hash, long size)
      throws IOException {
    try {
      InstallerStage.copy(dir, src, hash, size);
      throw new AssertionError("Expected copy failure");
    } catch (IOException expected) {
      // Expected.
    }
  }
}
