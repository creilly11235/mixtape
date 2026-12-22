package app.mixtape.y1;

import java.io.IOException;

/** Pure policy checks; Android package parser and installer UI need instrumentation. */
public final class UpdateInstallerPolicyTest {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  private static boolean allowed(String pkg, byte[][] oldKey, byte[][] newKey, int oldVersion,
      int newVersion, String owner, String oldOwner, String newOwner) {
    try {
      UpdateInstaller.validateIdentity("app.mixtape.y1", pkg, oldKey, newKey,
          oldVersion, newVersion, owner, oldOwner, newOwner);
      return true;
    } catch (IOException rejected) { return false; }
  }
  public static void main(String[] args) {
    byte[][] one = {new byte[] {1, 2, 3}};
    byte[][] other = {new byte[] {1, 2, 4}};
    byte[][] multiple = {new byte[] {1}, new byte[] {2}};
    check(allowed("app.mixtape.y1", one, one, 2, 3, "Scout", null, "Scout"));
    check(allowed("app.mixtape.y1", one, one, 2, 3, "River", "River", "River"));
    check(!allowed("other", one, one, 2, 3, "Scout", null, "Scout"));
    check(!allowed("app.mixtape.y1", one, other, 2, 3, "Scout", null, "Scout"));
    check(!allowed("app.mixtape.y1", one, multiple, 2, 3, "Scout", null, "Scout"));
    check(!allowed("app.mixtape.y1", null, one, 2, 3, "Scout", null, "Scout"));
    check(!allowed("app.mixtape.y1", new byte[][] {new byte[0]}, new byte[][] {new byte[0]}, 2, 3, "Scout", null, "Scout"));
    check(!allowed("app.mixtape.y1", one, one, 2, 2, "Scout", null, "Scout"));
    check(!allowed("app.mixtape.y1", one, one, 2, 1, "Scout", null, "Scout"));
    check(!allowed("app.mixtape.y1", one, one, 2, 3, "Scout", null, "River"));
    check(!allowed("app.mixtape.y1", one, one, 2, 3, "Scout", "River", "Scout"));
    check(!allowed("app.mixtape.y1", one, one, 2, 3, "Scout", null, null));
    check(UpdateInstaller.installResultMessage(-1, false, 0).equals("Update installed"));
    check(UpdateInstaller.installResultMessage(0, false, 0).equals("Update canceled"));
    check(UpdateInstaller.installResultMessage(1, false, 0).contains("no error code"));
    check(UpdateInstaller.installResultMessage(1, true, -4).contains("Not enough storage (code -4)"));
    check(UpdateInstaller.installResultMessage(1, true, -7).contains("conflicts with update (code -7)"));
    check(UpdateInstaller.installResultMessage(1, true, -19)
        .equals("Choose Phone for installation (code -19)"));
    check(UpdateInstaller.installResultMessage(1, true, -1234).contains("code -1234"));
    check(UpdateInstaller.installResultMessage(1, true, 0).contains("code 0"));
    check(UpdateInstaller.installResultMessage(0, true, -4).contains("code -4"));
    System.out.println("Update installer identity tests passed");
  }
}
