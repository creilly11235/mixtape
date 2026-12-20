package org.rockbox.kids;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** User-approved, normal Android package installer; no root or silent installation. */
public final class UpdateInstaller {
  public interface Callback { void status(String message, boolean available); }
  private static final String OWNER = "org.rockbox.kids.OWNER";
  private static final long MAX_APK_BYTES = 256L * 1024 * 1024;
  private final Activity activity;
  private final File mediaRoot;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private volatile int generation;
  private volatile boolean closed;

  public UpdateInstaller(Activity activity, File mediaRoot) {
    if (activity == null || mediaRoot == null) throw new IllegalArgumentException("Activity and media root required");
    this.activity = activity;
    this.mediaRoot = mediaRoot;
  }

  /** Called on the main thread. Does not launch an installer or alter a file. */
  public void check(String owner, Callback callback) { submit(owner, callback, false); }

  /** Revalidates the complete package off-thread before opening Android confirmation. */
  public void start(String owner, Callback callback) { submit(owner, callback, true); }

  private void submit(final String owner, final Callback callback, final boolean launch) {
    if (callback == null) throw new IllegalArgumentException("Callback required");
    if (closed) { callback.status("Update unavailable", false); return; }
    final int request = ++generation;
    callback.status("Checking update…", false);
    worker.execute(new Runnable() {
      public void run() {
        try {
          final Result result = verify(owner, request);
          main.post(new Runnable() { public void run() {
            if (closed || generation != request || activity.isFinishing()) return;
            try {
              if (!result.unchanged()) { callback.status("Update changed; check again", false); return; }
              if (!launch) { callback.status("Update available", true); return; }
              Intent intent = new Intent(Intent.ACTION_INSTALL_PACKAGE);
              intent.setPackage("com.android.packageinstaller");
              intent.setDataAndType(Uri.fromFile(result.file), "application/vnd.android.package-archive");
              ResolveInfo resolved = activity.getPackageManager().resolveActivity(intent, 0);
              if (resolved == null || resolved.activityInfo == null
                  || !"com.android.packageinstaller".equals(resolved.activityInfo.packageName)
                  || resolved.activityInfo.applicationInfo == null
                  || (resolved.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                callback.status("System installer unavailable", false); return;
              }
              activity.startActivity(intent);
              callback.status("Confirm update in Android", true);
            } catch (RuntimeException error) { callback.status("Could not open Android installer", false); }
          }});
        } catch (final Exception error) {
          main.post(new Runnable() { public void run() {
            if (!closed && generation == request && !activity.isFinishing()) callback.status("Update unavailable: " + error.getMessage(), false);
          }});
        }
      }
    });
  }

  private static final class Result {
    final File file; final long size, modified;
    Result(File file, long size, long modified) { this.file = file; this.size = size; this.modified = modified; }
    boolean unchanged() {
      try { return file.isFile() && file.length() == size && file.lastModified() == modified
          && file.getCanonicalFile().equals(file.getAbsoluteFile()); }
      catch (IOException e) { return false; }
    }
  }

  private Result verify(String owner, int request) throws Exception {
    if (owner == null || !owner.matches("[A-Za-z][A-Za-z0-9_-]{0,15}")) throw new IOException("invalid owner");
    File root = mediaRoot.getCanonicalFile();
    File folder = new File(root, "Update");
    if (!folder.getCanonicalFile().equals(folder.getAbsoluteFile()) || !folder.isDirectory())
      throw new IOException("Update folder missing or linked");
    File file = new File(folder, owner + "-Y1.apk");
    if (!file.getCanonicalFile().equals(file.getAbsoluteFile()) || !file.isFile())
      throw new IOException("owner update file missing or linked");
    long size = file.length(), modified = file.lastModified();
    if (size <= 0 || size > MAX_APK_BYTES) throw new IOException("invalid file size");
    byte[] first = hash(file, request);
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
    return new Result(file, size, modified);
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
