import app.mixtape.y1.Player;
import app.mixtape.y1.SettingsUpdates;
import java.util.Properties;

public class SettingsUpdateTest {
  static final class Packages implements SettingsUpdates.Scanner {
    SettingsUpdates.Callback pending;

    public void check(String owner, SettingsUpdates.Callback callback) {
      pending = callback;
    }

    int launches;

    public void start(String owner, SettingsUpdates.Callback callback) {
      pending = callback;
      launches++;
    }

    public void cancel() { pending = null; }

    void matchingSignedUpgrade() {
      if (pending != null) pending.status("Update available", true);
    }
  }

  final ListeningSessionTest.Output out = new ListeningSessionTest.Output();
  final Player player;
  final Packages packages = new Packages();
  final SettingsUpdates updates;
  String displayed = "";
  boolean everVisible;

  SettingsUpdateTest() throws Exception {
    player = new Player(ListeningSessionTest.catalog(), out, new Properties(), 1);
    updates = new SettingsUpdates(player, packages, () -> {
      displayed = player.updateStatus;
      everVisible |= !displayed.isEmpty() || player.updateAvailable;
    });
    player.holdMenu();
    updates.check("Scout");
  }

  void expectRows(String... expected) {
    java.util.List<String> rows = new java.util.ArrayList<String>();
    for (Player.Choice row : player.visibleSettings())
      rows.add((row == player.focusedSetting() ? "*" : "") + row.label + "=" + row.value(player));
    if (!rows.equals(java.util.Arrays.asList(expected)))
      throw new AssertionError("Unexpected Settings rows " + rows);
  }

  void doneSurvivesVerification(boolean rescan) {
    expectRows("*Volume=70%", "Volume limit=75%", "Bluetooth=›", "Built-in speaker=Off");
    updates.wheel(6);
    expectRows("Built-in speaker=Off", "Spoken titles=On", "Track selection=Off", "*Done=");
    packages.matchingSignedUpgrade();
    expectRows("Spoken titles=On", "Track selection=Off", "Update player=", "*Done=");
    if (rescan) {
      updates.check("Scout");
      packages.pending.status("Update unavailable", false);
      expectRows("Built-in speaker=Off", "Spoken titles=On", "Track selection=Off", "*Done=");
    }
    updates.center("Scout", null);
    if (player.screen != Player.HOME || packages.launches != 0)
      throw new AssertionError("Done started an update or left Settings open");
  }

  void missingPackagesNeverShowProgress() throws Exception {
    packages.pending.status("Update unavailable", false);
    if (everVisible) throw new AssertionError("Missing packages changed Settings");
    updates.wheel(6);
    updates.center("Scout", message -> { throw new AssertionError(message); });
    if (player.screen != Player.HOME) throw new AssertionError("Done did not close Settings");
  }

  void checkingIsVisibleWithoutAddingARow() throws Exception {
    packages.pending.candidateFound();
    if (!"Checking update…".equals(displayed) || player.updateAvailable)
      throw new AssertionError("Scan must show progress and hide Update player");
    updates.wheel(7);
    if (player.setting != 6) throw new AssertionError("Done should still be the last row");
    packages.pending.status("Update unavailable", false);
    if (!displayed.isEmpty() || player.updateAvailable)
      throw new AssertionError("A rejected package must leave ordinary Settings");
  }

  void selectingUpdateShowsPreparationOnce() throws Exception {
    packages.pending.candidateFound();
    updates.wheel(6);
    packages.matchingSignedUpgrade();
    if (!displayed.isEmpty() || player.focusedSetting() != Player.Choice.DONE)
      throw new AssertionError("Showing a verified update should leave Done focused");
    updates.wheel(-1);
    String[] error = {""};
    updates.center("Scout", message -> error[0] = message);
    if (!"Preparing update…".equals(displayed))
      throw new AssertionError("Center should immediately show preparation");
    updates.center("Scout", message -> error[0] = message);
    if (packages.launches != 1) throw new AssertionError("Duplicate update request");
    packages.pending.status("Update failed validation", false);
    if (!displayed.isEmpty() || player.updateAvailable
        || !"Update failed validation".equals(error[0]))
      throw new AssertionError("Revalidation failure should hide the update and explain the error");
  }

  void movingOffTheUpdateCancelsPreparation() throws Exception {
    packages.pending.candidateFound();
    packages.matchingSignedUpgrade();
    updates.wheel(6);
    updates.center("Scout", message -> { throw new AssertionError(message); });
    SettingsUpdates.Callback old = packages.pending;
    updates.wheel(-1);
    if (packages.pending != null || !player.updateStatus.isEmpty()
        || player.focusedSetting() != Player.Choice.TRACK_SELECTION)
      throw new AssertionError("Moving away should cancel preparation and clear status");
    old.status("Update failed validation", false);
    if (!player.updateAvailable) throw new AssertionError("Canceled preparation changed Settings");
    updates.wheel(1);
    updates.center("Scout", null);
    packages.pending.status("Confirm update in Android", true);
    updates.center("Scout", message -> { throw new AssertionError(message); });
    if (packages.launches != 2 || !player.updateStatus.isEmpty())
      throw new AssertionError("Retry should prepare once and clear status at Android handoff");
  }

  void menuSavesEditDuringCheck(int row) throws Exception {
    packages.pending.candidateFound();
    int originalLimit = player.maxVolume;
    updates.wheel(row);
    if (row == 0) updates.center("Scout", null);
    else player.playPause();
    updates.wheel(-10);
    updates.menu();
    if (player.screen != Player.SETTINGS || player.adjusting)
      throw new AssertionError("Menu should finish the edit in Settings");
    Player restored = new Player(ListeningSessionTest.catalog(), out, out.saved, 1);
    if (row == 0 ? restored.volume != 60 : restored.maxVolume != originalLimit - 10)
      throw new AssertionError("Menu did not save the adjustment");
    if (row == 1) {
      player.playPause();
      updates.wheel(20);
      updates.menu();
      expectRows("Volume=65%", "*Volume limit=85%", "Bluetooth=›", "Built-in speaker=Off");
    }
    packages.matchingSignedUpgrade();
    if (!player.updateAvailable) throw new AssertionError("Menu lost the pending package check");
    updates.wheel(6 - row);
    updates.center("Scout", null);
    if (packages.launches != 1) throw new AssertionError("Update player unavailable");
  }

  void leavingSettingsCancelsCheck() throws Exception {
    packages.pending.candidateFound();
    SettingsUpdates.Callback oldResult = packages.pending;
    updates.menu();
    if (player.screen != Player.HOME || packages.pending != null || !player.updateStatus.isEmpty())
      throw new AssertionError("Leaving Settings should cancel the scan");
    player.holdMenu();
    updates.check("Scout");
    oldResult.candidateFound();
    oldResult.status("Update available", true);
    if (player.updateAvailable || !player.updateStatus.isEmpty())
      throw new AssertionError("Previous visit exposed stale progress or a stale result");
    packages.pending.candidateFound();
    packages.matchingSignedUpgrade();
    if (!player.updateAvailable) throw new AssertionError("New visit lost its own result");
  }

  public static void main(String[] args) throws Exception {
    new SettingsUpdateTest().doneSurvivesVerification(false);
    new SettingsUpdateTest().doneSurvivesVerification(true);
    new SettingsUpdateTest().missingPackagesNeverShowProgress();
    new SettingsUpdateTest().checkingIsVisibleWithoutAddingARow();
    new SettingsUpdateTest().selectingUpdateShowsPreparationOnce();
    new SettingsUpdateTest().movingOffTheUpdateCancelsPreparation();
    new SettingsUpdateTest().leavingSettingsCancelsCheck();
    new SettingsUpdateTest().menuSavesEditDuringCheck(0);
    new SettingsUpdateTest().menuSavesEditDuringCheck(1);
    System.out.println("Settings update tests passed");
  }
}
