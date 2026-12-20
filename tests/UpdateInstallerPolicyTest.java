package org.rockbox.kids;

import java.io.IOException;

/** Pure policy checks; Android package parser and installer UI need instrumentation. */
public final class UpdateInstallerPolicyTest {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  private static boolean allowed(String pkg, byte[][] oldKey, byte[][] newKey, int oldVersion,
      int newVersion, String owner, String oldOwner, String newOwner) {
    try {
      UpdateInstaller.validateIdentity("org.rockbox.kids", pkg, oldKey, newKey,
          oldVersion, newVersion, owner, oldOwner, newOwner);
      return true;
    } catch (IOException rejected) { return false; }
  }
  public static void main(String[] args) {
    byte[][] one = {new byte[] {1, 2, 3}};
    byte[][] other = {new byte[] {1, 2, 4}};
    byte[][] multiple = {new byte[] {1}, new byte[] {2}};
    check(allowed("org.rockbox.kids", one, one, 2, 3, "Scout", null, "Scout"));
    check(allowed("org.rockbox.kids", one, one, 2, 3, "River", "River", "River"));
    check(!allowed("other", one, one, 2, 3, "Scout", null, "Scout"));
    check(!allowed("org.rockbox.kids", one, other, 2, 3, "Scout", null, "Scout"));
    check(!allowed("org.rockbox.kids", one, multiple, 2, 3, "Scout", null, "Scout"));
    check(!allowed("org.rockbox.kids", null, one, 2, 3, "Scout", null, "Scout"));
    check(!allowed("org.rockbox.kids", new byte[][] {new byte[0]}, new byte[][] {new byte[0]}, 2, 3, "Scout", null, "Scout"));
    check(!allowed("org.rockbox.kids", one, one, 2, 2, "Scout", null, "Scout"));
    check(!allowed("org.rockbox.kids", one, one, 2, 1, "Scout", null, "Scout"));
    check(!allowed("org.rockbox.kids", one, one, 2, 3, "Scout", null, "River"));
    check(!allowed("org.rockbox.kids", one, one, 2, 3, "Scout", "River", "Scout"));
    check(!allowed("org.rockbox.kids", one, one, 2, 3, "Scout", null, null));
    System.out.println("Update installer identity tests passed");
  }
}
