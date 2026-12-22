package app.mixtape.y1;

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
  private Path candidate;
  int validationMs = 10000;
  String identity = "new", replay = "current";
  final Updates updates = new Updates();
  int focus = 2, location = 1;
  boolean modern() { return !replay.equals("legacy") && Updates.API.equals("v9"); }
  boolean picker() { return replay.equals("picker"); }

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

  void input(String event, long now) {
    if (!phase.equals("dialog")) return;
    if (event.equals("menu")) { finish(null); return; }
    if (event.equals("center")) {
      if (focus == 2) schedule("progress", now + 3000);
      else location = focus;
    } else if (picker()) {
      int step = event.startsWith("wheel ") ? Integer.parseInt(event.substring(6))
          : event.equals("next") ? 1 : event.equals("prev") ? -1 : 0;
      focus = Math.min(2, Math.max(0, focus + step));
    }
  }
  String phase = "idle", message = "";
  long due = -1;
  Integer code;
  private String owner = "Demo";

  Installer(Path root) throws Exception {
    Build.VERSION.SDK_INT = 17;
    candidate = Files.createDirectories(root.resolve("usb/Update")).resolve("Demo-Y1.apk");
    Files.writeString(candidate, "synthetic version 8 marker");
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
  boolean staged() {
    return activity.launched != null && activity.launched.data.file.isFile()
        && activity.launched.data.file.toPath().startsWith(Path.of(activity.app.dataDir));
  }

  void advance(Player player) throws Exception {
    if (phase.equals("progress")) {
      if (location == 1) finish(-19);
      else {
        finish(null); // Release the simulated handoff. No install outcome is asserted.
        schedule("unverified", -1);
        message = "Phone selected. Installation unverified.";
      }
      return;
    }
    boolean launch = phase.equals("validating");
    boolean valid = updates.execute(updater, owner, launch, player);
    if (valid && launch) {
      if (!staged() || !activity.launched.returnResult ||
          Files.mismatch(activity.launched.data.file.toPath(), candidate) != -1)
        throw new IOException("Unexpected installer handoff");
      focus = 2;
      location = 1;
      schedule("dialog", -1);
    } else schedule(valid ? "ready" : "unavailable", -1);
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
    if (modal()) finish(null);
    updates.clear();
    updater.cancel();
    schedule("idle", -1);
  }


  public void close() { cancel(); updater.close(); }
}
