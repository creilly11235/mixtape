package app.mixtape.y1;

import app.mixtape.y1.SettingsUpdates.Callback;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** User-approved, normal Android package installer; no root or silent installation. */
public final class UpdateInstaller implements SettingsUpdates.Scanner {
  private static final String OWNER = "app.mixtape.y1.OWNER";
  private static final long MAX_APK_BYTES = 256L * 1024 * 1024;
  private final Activity activity;
  private final File mediaRoot;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private static final int INSTALL_REQUEST = 14321;
  private File handedOff;
  private volatile int generation;
  private volatile boolean closed;

  public UpdateInstaller(Activity activity, File mediaRoot) {
    if (activity == null || mediaRoot == null) throw new IllegalArgumentException("Activity and media root required");
    this.activity = activity;
    this.mediaRoot = mediaRoot;
    if (Build.VERSION.SDK_INT == 17) {
      final File dataDir = new File(activity.getApplicationInfo().dataDir);
      worker.execute(new Runnable() { public void run() {
        InstallerStage.cleanup(dataDir, System.currentTimeMillis() - 60L * 60 * 1000);
      }});
      scheduleStaleSweep(main, dataDir);
    }
  }

  private static void scheduleStaleSweep(Handler handler, final File dataDir) {
    // A replacement can end the activity before its result; sweep again if this process survives.
    handler.postDelayed(new Runnable() { public void run() {
      new Thread(new Runnable() { public void run() {
        InstallerStage.cleanup(dataDir, System.currentTimeMillis() - 60L * 60 * 1000);
      }}, "installer-cleanup").start();
    }}, 60L * 60 * 1000 + 1000);
  }

  /** Called on the main thread. Does not launch an installer or alter a file. */
  public void check(String owner, Callback callback) { submit(owner, callback, false); }

  /** Revalidates the complete package off-thread before opening Android confirmation. */
  public void start(String owner, Callback callback) { submit(owner, callback, true); }

  private void submit(final String owner, final Callback callback, final boolean launch) {
    if (callback == null) throw new IllegalArgumentException("Callback required");
    if (closed) { callback.status("Update unavailable", false); return; }
    if (launch && Build.VERSION.SDK_INT == 17 && handedOff != null) {
      callback.status("Update already open in Android", false); return;
    }
    final int request = ++generation;
    worker.execute(new Runnable() {
      public void run() {
        try {
          Result checked = verify(owner, request, launch ? null : callback);
          if (launch && Build.VERSION.SDK_INT == 17) {
            File staged = null;
            try {
              File dataDir = new File(activity.getApplicationInfo().dataDir);
              if (dataDir.getUsableSpace() < checked.size) throw new StageFailure("Not enough storage for update");
              try {
                staged = InstallerStage.copy(dataDir, checked.file, checked.digest, checked.size);
              } catch (IOException error) {
                throw new StageFailure("Could not prepare update");
              }
              checked = verifyFile(owner, request, staged, checked.digest);
            } catch (Exception error) {
              if (staged != null) InstallerStage.discard(staged);
              throw error;
            }
          }
          final Result result = checked;
          main.post(new Runnable() { public void run() {
            if (closed || generation != request || activity.isFinishing()) {
              if (result.staged) InstallerStage.discard(result.file);
              return;
            }
            try {
              if (!result.unchanged()) {
                if (result.staged) InstallerStage.discard(result.file);
                callback.status("Update changed; check again", false); return;
              }
              if (!launch) { callback.status("Update available", true); return; }
              Intent intent = new Intent(Intent.ACTION_INSTALL_PACKAGE);
              intent.setPackage("com.android.packageinstaller");
              intent.setDataAndType(Uri.fromFile(result.file), "application/vnd.android.package-archive");
              ResolveInfo resolved = activity.getPackageManager().resolveActivity(intent, 0);
              if (resolved == null || resolved.activityInfo == null
                  || !"com.android.packageinstaller".equals(resolved.activityInfo.packageName)
                  || resolved.activityInfo.applicationInfo == null
                  || (resolved.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                if (result.staged) InstallerStage.discard(result.file);
                callback.status("System installer unavailable", false); return;
              }
              if (result.staged) {
                intent.putExtra(Intent.EXTRA_RETURN_RESULT, true);
                activity.startActivityForResult(intent, INSTALL_REQUEST);
                handedOff = result.file;
              } else activity.startActivity(intent);
              callback.status("Confirm update in Android", true);
            } catch (RuntimeException error) {
              if (result.staged) InstallerStage.discard(result.file);
              callback.status("Could not open Android installer", false);
            }
          }});
        } catch (final Exception error) {
          main.post(new Runnable() { public void run() {
            if (!closed && generation == request && !activity.isFinishing())
              callback.status(Build.VERSION.SDK_INT == 17 && launch
                  ? (error instanceof StageFailure ? error.getMessage() : "Update failed validation")
                  : "Update unavailable: " + error.getMessage(), false);
          }});
        }
      }
    });
  }

  private static final class StageFailure extends IOException {
    StageFailure(String message) { super(message); }
  }

  private static final class Result {
    final File file; final long size, modified; final byte[] digest; final boolean staged;
    Result(File file, long size, long modified, byte[] digest, boolean staged) {
      this.file = file; this.size = size; this.modified = modified; this.digest = digest; this.staged = staged;
    }
    boolean unchanged() {
      try { return file.isFile() && file.length() == size && file.lastModified() == modified
          && file.getCanonicalFile().equals(file.getAbsoluteFile()); }
      catch (IOException e) { return false; }
    }
  }

  private Result verify(String owner, final int request, final Callback scan) throws Exception {
    if (owner == null || !owner.matches("[A-Za-z][A-Za-z0-9_-]{0,15}")) throw new IOException("invalid owner");
    File root = mediaRoot.getCanonicalFile();
    File folder = new File(root, "Update");
    if (!folder.getCanonicalFile().equals(folder.getAbsoluteFile()) || !folder.isDirectory())
      throw new IOException("Update folder missing or linked");
    File file = new File(folder, owner + "-Y1.apk");
    if (!file.getCanonicalFile().equals(file.getAbsoluteFile()) || !file.isFile())
      throw new IOException("owner update file missing or linked");
    if (scan != null) main.post(new Runnable() { public void run() {
      if (!closed && generation == request && !activity.isFinishing()) scan.candidateFound();
    }});
    return verifyFile(owner, request, file, null);
  }

  private Result verifyFile(String owner, int request, File file, byte[] expectedDigest) throws Exception {
    long size = file.length(), modified = file.lastModified();
    if (size <= 0 || size > MAX_APK_BYTES) throw new IOException("invalid file size");
    byte[] first = hash(file, request);
    if (expectedDigest != null && !MessageDigest.isEqual(expectedDigest, first))
      throw new IOException("staged update changed");
    PackageManager pm = activity.getPackageManager();
    int flags = PackageManager.GET_SIGNATURES | PackageManager.GET_META_DATA;
    PackageInfo current = pm.getPackageInfo(activity.getPackageName(), flags);
    PackageInfo next = pm.getPackageArchiveInfo(file.getPath(), flags);
    if (next == null || current == null) throw new IOException("package could not be read");
    byte[][] currentSigners = signatures(current);
    byte[][] nextSigners = signatures(next);
    ApplicationInfo nextApp = next.applicationInfo;
    String candidateOwner = nextApp == null || nextApp.metaData == null ? null : nextApp.metaData.getString(OWNER);
    ApplicationInfo currentApp = current.applicationInfo;
    String installedOwner = currentApp == null || currentApp.metaData == null ? null : currentApp.metaData.getString(OWNER);
    if (currentApp != null && currentApp.metaData != null && currentApp.metaData.containsKey(OWNER)
        && installedOwner == null) throw new IOException("installed owner metadata invalid");
    validateIdentity(activity.getPackageName(), next.packageName, currentSigners, nextSigners,
        current.versionCode, next.versionCode, owner, installedOwner, candidateOwner);
    if (!MessageDigest.isEqual(first, hash(file, request)) || file.length() != size || file.lastModified() != modified
        || !file.getCanonicalFile().equals(file.getAbsoluteFile())) throw new IOException("file changed during check");
    return new Result(file, size, modified, first, expectedDigest != null);
  }

  private static byte[][] signatures(PackageInfo info) {
    if (info.signatures == null) return null;
    byte[][] values = new byte[info.signatures.length][];
    for (int i = 0; i < values.length; i++) {
      if (info.signatures[i] == null) return null;
      values[i] = info.signatures[i].toByteArray();
    }
    return values;
  }

  /** Pure identity policy; Android archive parsing and file stability checks surround this. */
  static void validateIdentity(String expectedPackage, String candidatePackage,
      byte[][] currentSigners, byte[][] candidateSigners, int currentVersion, int newVersion,
      String owner, String installedOwner, String candidateOwner) throws IOException {
    if (owner == null || !owner.matches("[A-Za-z][A-Za-z0-9_-]{0,15}")) throw new IOException("invalid owner");
    if (expectedPackage == null || !expectedPackage.equals(candidatePackage)) throw new IOException("wrong package");
    if (currentSigners == null || currentSigners.length != 1 || currentSigners[0] == null || currentSigners[0].length == 0
        || candidateSigners == null || candidateSigners.length != 1 || candidateSigners[0] == null || candidateSigners[0].length == 0
        || !MessageDigest.isEqual(currentSigners[0], candidateSigners[0])) throw new IOException("signature mismatch");
    if (newVersion <= currentVersion) throw new IOException("version is not newer");
    if (!owner.equals(candidateOwner)) throw new IOException("owner mismatch");
    if (installedOwner != null && !owner.equals(installedOwner)) throw new IOException("installed owner mismatch");
  }

  private static final String INSTALL_RESULT = "android.intent.extra.INSTALL_RESULT";

  boolean onActivityResult(int requestCode, int resultCode, Intent data) {
    if (requestCode != INSTALL_REQUEST) return false;
    if (handedOff != null) InstallerStage.discard(handedOff);
    handedOff = null;
    boolean hasCode = data != null && data.hasExtra(INSTALL_RESULT);
    int code = hasCode ? data.getIntExtra(INSTALL_RESULT, 0) : 0;
    android.widget.Toast.makeText(activity, installResultMessage(resultCode, hasCode, code),
        android.widget.Toast.LENGTH_LONG).show();
    return true;
  }

  static String installResultMessage(int resultCode, boolean hasCode, int code) {
    if (resultCode == Activity.RESULT_OK) return "Update installed";
    if (hasCode) {
      String reason;
      switch (code) {
        case -1: reason = "App already exists"; break;
        case -2: reason = "Invalid update package"; break;
        case -4: reason = "Not enough storage"; break;
        case -7: reason = "Existing app conflicts with update"; break;
        case -9: reason = "Required library missing"; break;
        case -19: reason = "Choose Phone for installation"; break;
        default: reason = "Android could not install the update"; break;
      }
      return reason + " (code " + code + ")";
    }
    if (resultCode == Activity.RESULT_CANCELED) return "Update canceled";
    return "Android did not install the update (no error code)";
  }

  /** Invalidate pending work without closing the activity-owned installer. */
  public void cancel() { ++generation; }

  private byte[] hash(File file, int request) throws Exception {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    FileInputStream stream = new FileInputStream(file);
    try {
      byte[] buffer = new byte[65536]; int count;
      while ((count = stream.read(buffer)) != -1) {
        if (closed || generation != request || Thread.currentThread().isInterrupted()) throw new IOException("check canceled");
        digest.update(buffer, 0, count);
      }
    } finally { stream.close(); }
    return digest.digest();
  }

  public void close() {
    closed = true;
    ++generation;
    worker.shutdownNow();
  }
}
