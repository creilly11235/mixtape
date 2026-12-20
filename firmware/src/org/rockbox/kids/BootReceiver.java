package org.rockbox.kids;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.util.Log;

/** Optional system-image flavor; normal installations never register this receiver. */
public final class BootReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
    if (Build.VERSION.SDK_INT != 17
        || (context.getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) == 0) return;
    try {
      Intent launch = new Intent(context, KidsActivity.class);
      launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      context.startActivity(launch);
    } catch (RuntimeException error) {
      Log.w("Rock Box Kids", "Unable to launch after boot", error);
    }
  }
}
