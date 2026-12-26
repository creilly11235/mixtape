package app.mixtape.y1;

import app.mixtape.y1.Controls.Press;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.*;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;
import java.io.IOException;
import java.nio.file.*;


/**
 * Scripted API 17 surroundings for the actual check, stage, handoff and result logic.
 * Never loads an APK. Time is supplied by the driver, not measured on the host.
 */
final class Installer implements AutoCloseable {
  private final Activity activity = new Activity();
  private final UpdateInstaller updater;
  private static final String MARKER = "synthetic version 8 marker";
  private final Path blockedStage;
  boolean failStage;
  private Path candidate;
  int validationMs = 10000;
  String identity = "new", replay = "current";
  final Updates updates = new Updates();
  static final int UNKNOWN = -1, PHONE = 0, STORAGE_CARD = 1, OK = 2;
  int focus = UNKNOWN, location = UNKNOWN;

  Integer focusedRow() {
    return phase.equals("dialog") && focus != UNKNOWN ? focus : null;
  }
  String selectedLocation() {
    return modal() ? locationName(location) : null;
  }
  static String locationName(int row) {
    return switch (row) {
      case PHONE -> "Phone";
      case STORAGE_CARD -> "Storage card";
      default -> null;
    };
  }

  boolean modern() { return !replay.equals("legacy") && Updates.API.equals("v9"); }
  boolean picker() { return replay.equals("picker"); }
  Integer mounted() {
    return switch (replay) {
      case "mounts-1" -> 1;
      case "mounts-2" -> 2;
      default -> null;
    };
  }

  void check(Player player, long now) {
    player.setUpdateAvailable(false);
    if (modern()) updates.check(player, owner);
    schedule("checking", now + 20000);
  }
  void select(Player player, long now) {
    if (modern()) updates.select(player, owner);
    schedule("validating", now + validationMs);
  }
  void moveAway() {
    updates.clear();
    schedule("ready", -1);
  }

  void input(Press button, int steps, long now) {
    if (phase.equals("progress")) return;
    if (button == Press.MENU) { finish(null); return; }
    if (focusedRow() == null) return;
    if (button == Press.CENTER) {
      if (focus == OK) schedule("progress", now + 3000);
      else location = focus;
    } else if (picker()) {
      focus = Math.min(OK, Math.max(PHONE, focus + steps));
    }
  }
  String phase = "idle", message = "";
  long due = -1;
  Integer code;
  private String owner = "Demo";

  Installer(Path root) throws Exception {
    Build.VERSION.SDK_INT = 17;
    candidate = Files.createDirectories(root.resolve("usb/Update")).resolve("Demo-Y1.apk");
    Files.writeString(candidate, MARKER);
    blockedStage = Files.createFile(root.resolve("blocked-stage"));
    activity.app = new ApplicationInfo();
    activity.app.dataDir = Files.createDirectories(root.resolve("internal")).toRealPath().toString();
    activity.pm = new PackageManager();
    activity.pm.current = metadata(7);
    activity.pm.next = metadata(8);
    ActivityInfo target = new ActivityInfo();
    target.packageName = "com.android.packageinstaller";
    target.applicationInfo = new ApplicationInfo();
    target.applicationInfo.flags = ApplicationInfo.FLAG_SYSTEM;
    activity.pm.resolved = new ResolveInfo();
    activity.pm.resolved.activityInfo = target;
    updater = new UpdateInstaller(activity, candidate.getParent().getParent().toFile());
  }

  private PackageInfo metadata(int version) {
    PackageInfo info = new PackageInfo();
    info.versionCode = version;
    info.packageName = activity.getPackageName();
    info.signatures = new Signature[]{new Signature(new byte[]{7,8})};
    info.applicationInfo = new ApplicationInfo();
    info.applicationInfo.metaData = new Bundle();
    info.applicationInfo.metaData.putString("app.mixtape.y1.OWNER", owner);
    return info;
  }

  void profile(boolean tracks) throws IOException {
    owner = tracks ? "Studio" : "Demo";
    Path next = candidate.resolveSibling(owner + "-Y1.apk");
    if (!next.equals(candidate)) candidate = Files.move(candidate, next);
    activity.pm.current = metadata(7);
    candidate("new");
  }

  void candidate(String identity) {
    this.identity = identity;
    activity.pm.next = metadata(identity.equals("same") ? 7 : 8);
    if (identity.equals("wrong"))
      activity.pm.next.applicationInfo.metaData.putString("app.mixtape.y1.OWNER", owner.equals("Demo") ? "Studio" : "Demo");
  }

  void schedule(String next, long deadline) {
    phase = next;
    due = deadline;
    message = "";
    code = null;
  }

  boolean modal() { return phase.equals("dialog") || phase.equals("progress"); }
  boolean awaitingResult() {
    return modal() || phase.equals("handoff") || phase.equals("missing-result");
  }
  boolean stagePresent() throws IOException {
    try (var files = Files.list(Path.of(activity.app.dataDir))) {
      return files.anyMatch(f -> f.getFileName().toString().startsWith("installer-stage-"));
    }
  }

  Runnable holdHandoff() throws Exception {
    if (!phase.equals("validating") || failStage)
      throw new IllegalArgumentException("Expected validation with normal staging");
    var pending = android.os.Handler.deferNext();
    updater.start(owner, new SettingsUpdates.Callback() {
      public void candidateFound() {}
      public void status(String text, boolean ok) {
        throw new IllegalStateException("Canceled launch delivered a result: " + text);
      }
    });
    Runnable result = pending.get(5, java.util.concurrent.TimeUnit.SECONDS);
    if (!stagePresent()) throw new IllegalArgumentException("No verified stage to interrupt");
    return result;
  }

  boolean sourceIntact() throws IOException {
    return Files.isRegularFile(candidate) && Files.readString(candidate).equals(MARKER);
  }

  boolean staged() {
    return activity.launched != null && activity.launched.data.file.isFile()
        && activity.launched.data.file.toPath().startsWith(Path.of(activity.app.dataDir));
  }

  void advance(Player player) throws Exception {
    if (phase.equals("progress")) {
      if (replay.equals("missing-result")) schedule("missing-result", -1);
      else if (!picker() || location == STORAGE_CARD) finish(-19); // Blank replays inject the code independently of selection.
      else {
        finish(null); // Release the simulated handoff. No install outcome is asserted.
        schedule("unverified", -1);
        message = "Phone selected. Installation unverified.";
      }
      return;
    }
    boolean launch = phase.equals("validating");
    String internal = activity.app.dataDir;
    // A regular file in place of the private directory makes InstallerStage.copy fail.
    if (launch && failStage) activity.app.dataDir = blockedStage.toString();
    Updates.Result result;
    try {
      result = updates.execute(updater, owner, launch, player);
    } finally {
      activity.app.dataDir = internal;
    }
    if (result.ok() && launch) {
      if (!staged() || !activity.launched.returnResult ||
          Files.mismatch(activity.launched.data.file.toPath(), candidate) != -1)
        throw new IOException("Unexpected installer handoff");
      focus = replay.equals("unknown-focus") || mounted() != null ? UNKNOWN : OK;
      location = picker() ? STORAGE_CARD : UNKNOWN;
      schedule(mounted() == null ? "dialog" : "handoff", -1);
    } else {
      schedule(result.ok() ? "ready" : "unavailable", -1);
      if (launch && !result.ok()) message = result.text();
    }
  }

  void finish(Integer result) {
    Intent returned = result == null ? null :
        new Intent().putExtra("android.intent.extra.INSTALL_RESULT", result);
    Toast.last = null;
    if (!updater.onActivityResult(activity.request, Activity.RESULT_CANCELED, returned)
        || staged() || Toast.last == null) throw new IllegalStateException("Bad result or cleanup");
    schedule(result == null ? "canceled" : "failed", -1);
    message = replay.equals("legacy") && result != null
        ? "Android could not install the update (code -19)" : Toast.last;
    code = result;
  }

  void cancel() {
    if (awaitingResult()) finish(null);
    updates.clear();
    updater.cancel();
    schedule("idle", -1);
  }


  public void close() { cancel(); updater.close(); }
}
