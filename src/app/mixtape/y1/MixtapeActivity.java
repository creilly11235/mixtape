package app.mixtape.y1;

import android.app.Activity;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.media.AudioManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Toast;
import java.io.InputStream;
import app.mixtape.y1.Y1Keys;

/** Full-screen activity; audio continues while the screen is off. */
public final class MixtapeActivity extends Activity {
  private final Handler handler = new Handler();
  private Player player;
  private AudioOutput audio;
  private MixtapeView view;
  private BluetoothMenu bluetooth;
  private Y1Bluetooth bluetoothBackend;
  private UpdateInstaller updater;
  private SettingsUpdates settingsUpdates;
  private boolean activityVisible;
  private boolean splash = true, menuDown = false, held = false, destroyed = false;
  private int holdScreen = -1;
  private boolean firmware, centerDown, centerHeld;
  private boolean wiredConnected;
  private int routeRetries;
  private final Runnable freshRouteReconcile = new Runnable() {
    public void run() {
      if (audio == null || player == null) return;
      updateHeadphones();
    }
  };
  private final Runnable routeRefresh = new Runnable() {
    public void run() {
      if (audio == null || player == null) return;
      updateHeadphones();
      if (--routeRetries > 0) handler.postDelayed(this, 500);
    }
  };
  private int centerKey = -1;
  private Integer oldSound, oldHaptic;
  private final Runnable holdCenter =
      new Runnable() {
        public void run() {
          if (!firmware || !centerDown) return;
          centerHeld = true;
          stopAndSave();
          // Android 4.2's system ShutdownActivity accepts KEY_CONFIRM=false, as in RockboxService.
          Intent intent = new Intent("android.intent.action.ACTION_REQUEST_SHUTDOWN");
          intent.setPackage("android");
          intent.putExtra("android.intent.extra.KEY_CONFIRM", false);
          intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          try {
            if (checkCallingOrSelfPermission("android.permission.SHUTDOWN")
                    != PackageManager.PERMISSION_GRANTED
                || intent.resolveActivity(getPackageManager()) == null) {
              finish();
              return;
            }
            startActivity(intent);
            // Keep Mixtape behind Android's shutdown screen; fall back if shutdown stalls.
            handler.postDelayed(new Runnable() { public void run() { finish(); } }, 10000);
          } catch (RuntimeException unavailable) {
            finish();
          }
        }
      };
  private final Runnable hideSplash =
      new Runnable() {
        public void run() {
          splash = false;
          view.finishSplash();
        }
      };
  private final Runnable dwell =
      new Runnable() {
        public void run() {
          updateHeadphones();
          player.dwell();
          view.refresh(0);
        }
      };
  private final Runnable holdMenu =
      new Runnable() {
        public void run() {
          if (!menuDown || player.screen != holdScreen) return;
          if (holdScreen == Player.HOME) {
            held = true;
            player.holdMenu();
            checkForUpdate();
            view.refresh(0);
          } else if (holdScreen == Player.SETTINGS && !player.adjusting) {
            held = true;
            handler.removeCallbacks(dwell);
            stopAndSave();
            finish();
          }
        }
      };
  private final BroadcastReceiver batteryReceiver =
      new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
          int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
              scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
          if (level >= 0 && scale > 0) {
            int percent = Math.max(0, Math.min(100, level * 100 / scale));
            view.battery(percent);
            int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
            int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
            boolean charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
            player.batteryStatus(percent, charging);
            view.refresh(0);
          }
        }
      };

  private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
    public void onReceive(Context context, Intent intent) {
      if (audio == null || intent == null) return;
      String action = intent.getAction();
      if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(action)) {
        HeadphoneRoute.state.noteNoisyAt(android.os.SystemClock.elapsedRealtime());
        wiredConnected = false;
        routeLost();
      } else if (Intent.ACTION_HEADSET_PLUG.equals(action)) {
        int state = intent.getIntExtra("state", -1);
        if (state != 0 && state != 1) return;
        boolean lost = HeadphoneRoute.wiredLoss(state, wiredConnected, isInitialStickyBroadcast());
        wiredConnected = state == 1;
        HeadphoneRoute.state.noteWired(wiredConnected);
        if (lost) routeLost();
        else {
          updateHeadphones();
          if (wiredConnected) scheduleRouteRefresh();
        }
      } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
        updateHeadphones();
        scheduleRouteRefresh();
      } else if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(action)) {
        int previous = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1);
        int current = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1);
        if (current == BluetoothProfile.STATE_CONNECTED) {
          HeadphoneRoute.state.noteBluetooth(true);
          updateHeadphones();
          scheduleRouteRefresh();
        } else if (HeadphoneRoute.bluetoothLoss(previous, current)) {
          HeadphoneRoute.state.noteBluetooth(false);
          routeLost();
        }
      }
    }
  };

  private void scheduleRouteRefresh() {
    handler.removeCallbacks(routeRefresh);
    routeRetries = 20;
    handler.postDelayed(routeRefresh, 500);
  }

  private void routeLost() {
    handler.removeCallbacks(routeRefresh);
    handler.removeCallbacks(dwell);
    audio.tick();
    player.setHeadphonesConnected(false);
    player.pauseForSafety();
    view.setOutput(MediaRoute.Output.NONE);
    // A separately connected alternate route may become available, but does not resume audio.
    scheduleRouteRefresh();
    view.refresh(0);
  }

  private void updateHeadphones() {
    if (player == null) return;
    MediaRoute.Output output = HeadphoneRoute.output(this);
    if (view != null) view.setOutput(output);
    boolean wasConnected = player.headphonesConnected;
    boolean wasRequired = player.headphonesRequired;
    boolean wasPaused = player.paused;
    boolean wasSpeaking = player.speaking;
    player.setHeadphonesConnected(output != MediaRoute.Output.NONE);
    if (view != null && (wasConnected != player.headphonesConnected
        || wasRequired != player.headphonesRequired || wasPaused != player.paused
        || wasSpeaking != player.speaking)) view.refresh(0);
  }

  private void openBluetooth() {
    bluetooth.open();
    view.refreshBluetooth();
  }

  private void openSystemBluetoothSettings() {
    Intent intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
    intent.setPackage("com.android.settings");
    try {
      if (intent.resolveActivity(getPackageManager()) == null) {
        bluetooth.message("Settings unavailable");
        return;
      }
      startActivity(intent);
    } catch (RuntimeException unavailable) {
      bluetooth.message("Settings unavailable");
    }
  }

  private String owner() { return Profile.NAME; }

  private void checkForUpdate() {
    if (updater == null || player.screen != Player.SETTINGS) return;
    settingsUpdates.check(owner());
  }

  private final SettingsUpdates.Failure updateFailure = new SettingsUpdates.Failure() {
    public void show(String message) {
      if (!destroyed && activityVisible)
        Toast.makeText(MixtapeActivity.this,
            Build.VERSION.SDK_INT == 17 ? message : "Update unavailable",
            Toast.LENGTH_SHORT).show();
    }
  };

  private void selectCurrent() {
    if (player.screen == Player.BLUETOOTH) {
      bluetooth.center();
      return;
    }
    int screen=player.screen;
    if (screen == Player.PLAYBACK) HeadphoneRoute.reconcileExplicitPlay(this);
    if (screen == Player.SHELF || screen == Player.PLAYBACK || screen == Player.DETAIL)
      updateHeadphones();
    if (screen == Player.SHELF || screen == Player.PLAYBACK || screen == Player.DETAIL
        || (screen == Player.SETTINGS && (player.setting == 2 || player.setting == 3))) audio.tick();
    if (screen == Player.SETTINGS) settingsUpdates.center(owner(), updateFailure);
    else player.center();
    if (player.screen == Player.PLAYBACK && player.headphonesRequired) scheduleRouteRefresh();
    if (screen != Player.BLUETOOTH && player.screen == Player.BLUETOOTH) openBluetooth();
  }

  private void navigateBack() {
    int previousScreen = player.screen;
    if (player.screen == Player.BLUETOOTH) {
      if (bluetooth.back()) return;
      bluetooth.close();
    }
    if (previousScreen == Player.SETTINGS) {
      settingsUpdates.menu();
      return;
    }
    player.menu();
    if (player.screen == Player.SETTINGS) checkForUpdate();
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    try {
      firmware = Build.VERSION.SDK_INT == 17
          && (getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0
          && checkCallingOrSelfPermission("android.permission.SHUTDOWN") == PackageManager.PERMISSION_GRANTED;
    } catch (RuntimeException unavailable) {
      firmware = false;
    }
    if (firmware) disableSystemFeedback();
    getWindow().setBackgroundDrawable(new ColorDrawable(Color.rgb(21, 34, 71)));
    getWindow().getDecorView().setSoundEffectsEnabled(false);
    getWindow().getDecorView().setHapticFeedbackEnabled(false);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    try {
      InputStream in = getAssets().open("catalog.tsv");
      final Library library;
      try {
        library = Library.read(in);
      } finally {
        in.close();
      }
      audio = new AudioOutput(this, Environment.getExternalStorageDirectory());
      updater = new UpdateInstaller(this, Environment.getExternalStorageDirectory());
      player = new Player(library, audio, AudioOutput.load(this), System.currentTimeMillis(), Profile.ALBUM_DETAILS);
      audio.bind(player);
      wiredConnected = HeadphoneRoute.wiredConnected(this);
      updateHeadphones();
      view = new MixtapeView(this, player);
      settingsUpdates = new SettingsUpdates(player, updater,
          new Runnable() { public void run() { view.refresh(0); } });
      bluetoothBackend = new Y1Bluetooth(this);
      bluetooth = new BluetoothMenu(bluetoothBackend,
          new Runnable() { public void run() { view.refreshBluetooth(); } },
          new Runnable() { public void run() { openSystemBluetoothSettings(); } });
      view.setBluetoothMenu(bluetooth);
      view.setSoundEffectsEnabled(false);
      view.setHapticFeedbackEnabled(false);
      setContentView(view);
      audio.setListener(
          new Runnable() {
            public void run() {
              view.refresh(0);
            }
          });
      new Thread(new Runnable() {
        public void run() {
          try {
            final java.util.List<Library.Cover> books =
                AudiobookLibrary.discover(Environment.getExternalStorageDirectory());
            handler.post(new Runnable() {
              public void run() {
                if (destroyed || isFinishing() || audio == null) return;
                library.addBooks(books);
                player.refreshBookShelf();
                view.invalidate();
              }
            });
          } catch (java.io.IOException ignored) {
            // A missing/unavailable optional Books folder leaves an empty shelf.
          }
        }
      }, "mixtape-books").start();
    } catch (Exception e) {
      throw new IllegalStateException("Unable to load Mixtape catalog", e);
    }
    registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    IntentFilter routes = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
    routes.addAction(Intent.ACTION_HEADSET_PLUG);
    routes.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
    routes.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
    registerReceiver(noisyReceiver, routes);
    handler.postDelayed(hideSplash, 1600);
  }

  // Save only values successfully changed; restore them when returning to stock.
  private void disableSystemFeedback() {
    try {
      int value =
          Settings.System.getInt(getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED);
      if (value != 0
          && Settings.System.putInt(getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 0))
        oldSound = value;
    } catch (Exception ignored) {
    }
    try {
      int value =
          Settings.System.getInt(getContentResolver(), Settings.System.HAPTIC_FEEDBACK_ENABLED);
      if (value != 0
          && Settings.System.putInt(
              getContentResolver(), Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)) oldHaptic = value;
    } catch (Exception ignored) {
    }
  }

  private void restoreSystemFeedback() {
    try {
      if (oldSound != null)
        Settings.System.putInt(
            getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, oldSound);
    } catch (Exception ignored) {
    }
    try {
      if (oldHaptic != null)
        Settings.System.putInt(
            getContentResolver(), Settings.System.HAPTIC_FEEDBACK_ENABLED, oldHaptic);
    } catch (Exception ignored) {
    }
    oldSound = null;
    oldHaptic = null;
  }

  private void stopAndSave() {
    if (audio == null) return;
    handler.removeCallbacks(dwell);
    handler.removeCallbacks(routeRefresh);
    handler.removeCallbacks(freshRouteReconcile);
    if (bluetooth != null) bluetooth.close();
    if (updater != null) updater.close();
    audio.tick();
    player.checkpoint();
    audio.setListener(null);
    audio.release();
    audio = null;
    restoreSystemFeedback();
  }

  private void wake() {
    if (splash) {
      handler.removeCallbacks(hideSplash);
      hideSplash.run();
    }
  }

  private void scheduleDwell(int screen, int home, int selected, int detailSelected) {
    if ((screen != player.screen || home != player.home || selected != player.selected || detailSelected != player.detailSelected)
        && (player.screen == Player.HOME || player.screen == Player.SHELF || player.screen == Player.DETAIL)) {
      handler.removeCallbacks(dwell);
      handler.postDelayed(dwell, 500);
    }
  }

  // Stock firmware can report directional wheel motion with Linux scan codes.
  // Playback consumes directional input; media keys remain transport controls.
  private int wheelDirection(int key, KeyEvent event) {
    if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
      if (event.getScanCode() == 103) return -1;
      if (event.getScanCode() == 108) return 1;
    }
    return Y1Keys.wheel(key);
  }

  @Override
  public boolean onKeyDown(int key, KeyEvent event) {
    if (audio == null) return true;
    if (player.screen == Player.PLAYBACK
        && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
            || key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
            || Y1Keys.wheel(key) != 0)) return true;
    if (player.batteryWarningVisible) {
      player.dismissBatteryWarning();
      view.refresh(0);
    }
    if (firmware && (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER)) {
      if (menuDown) {
        handler.removeCallbacks(holdMenu);
        held = true;
      }
      wake();
      if (centerDown && key != centerKey) {
        handler.removeCallbacks(holdCenter);
        centerHeld = true;
        return true;
      }
      if (event.getRepeatCount() == 0 && !centerDown) {
        centerDown = true;
        centerHeld = false;
        centerKey = key;
        handler.postDelayed(holdCenter, 3000);
      }
      return true;
    }
    if (centerDown) {
      handler.removeCallbacks(holdCenter);
      centerHeld = true;
    }
    if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_MENU) {
      wake();
      if (event.getRepeatCount() == 0) {
        menuDown = true;
        held = false;
        holdScreen = player.screen;
        if (holdScreen == Player.HOME || (holdScreen == Player.SETTINGS && !player.adjusting))
          handler.postDelayed(holdMenu, 3000);
      }
      return true;
    }
    if (menuDown) {
      handler.removeCallbacks(holdMenu);
      held = true;
    }
    int delta = wheelDirection(key, event);
    boolean center = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
    boolean previous = key == Y1Keys.PREVIOUS || (key == KeyEvent.KEYCODE_DPAD_LEFT && delta == 0);
    boolean next = key == Y1Keys.NEXT || (key == KeyEvent.KEYCODE_DPAD_RIGHT && delta == 0);
    if (delta == 0 && !center && !previous && !next && key != Y1Keys.PLAY)
      return super.onKeyDown(key, event);
    wake();
    if (key == Y1Keys.PLAY) { HeadphoneRoute.reconcileExplicitPlay(this); updateHeadphones(); }
    int screen = player.screen, home = player.home, selected = player.selected, detailSelected = player.detailSelected;
    if (event.getRepeatCount() == 0
        && !center && ((previous || next || key == Y1Keys.PLAY) && screen == Player.PLAYBACK)) {
      audio.tick();
    }
    if (delta != 0) {
      if (screen == Player.BLUETOOTH) bluetooth.wheel(delta);
      else if (screen == Player.SETTINGS) settingsUpdates.wheel(delta);
      else player.wheel(delta);
    } else if (event.getRepeatCount() == 0
        || ((screen == Player.SETTINGS || screen == Player.BLUETOOTH) && (previous || next))) {
      if (center || ((screen == Player.SETTINGS || screen == Player.BLUETOOTH) && key == Y1Keys.PLAY)) {
        selectCurrent();
      } else if (screen == Player.BLUETOOTH && (previous || next)) {
        bluetooth.wheel(previous ? -1 : 1);
      } else if (screen == Player.SETTINGS && (previous || next)) {
        settingsUpdates.wheel(previous ? -1 : 1);
      } else if (previous) player.skip(-1);
      else if (next) player.skip(1);
      else {
        player.playPause();
        if (player.headphonesRequired) scheduleRouteRefresh();
      }
    }
    int direction = delta != 0 ? delta : previous ? -1 : next ? 1 : 0;
    view.refresh(direction);
    scheduleDwell(screen, home, selected, detailSelected);
    return true;
  }

  @Override
  public boolean onKeyUp(int key, KeyEvent event) {
    if (audio == null) return true;
    if (firmware && (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER)) {
      if (key != centerKey) return true;
      handler.removeCallbacks(holdCenter);
      if (centerDown && !centerHeld && !event.isCanceled()) {
        int screen = player.screen, home = player.home, selected = player.selected, detailSelected = player.detailSelected;
        selectCurrent();
        view.refresh(0);
        scheduleDwell(screen, home, selected, detailSelected);
      }
      centerDown = false;
      centerHeld = false;
      centerKey = -1;
      return true;
    }
    if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_MENU) {
      handler.removeCallbacks(holdMenu);
      if (menuDown && !held && !event.isCanceled()) {
        int screen = player.screen, home = player.home, selected = player.selected, detailSelected = player.detailSelected;
        navigateBack();
        view.refresh(0);
        scheduleDwell(screen, home, selected, detailSelected);
      }
      menuDown = false;
      held = false;
      return true;
    }
    if (wheelDirection(key, event) != 0
        || key == Y1Keys.PREVIOUS
        || key == Y1Keys.NEXT
        || key == Y1Keys.PLAY
        || key == KeyEvent.KEYCODE_DPAD_CENTER
        || key == KeyEvent.KEYCODE_ENTER
        || key == KeyEvent.KEYCODE_DPAD_LEFT
        || key == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
    return super.onKeyUp(key, event);
  }

  @Override
  protected void onResume() {
    super.onResume();
    activityVisible = true;
    if (bluetoothBackend != null) {
      bluetoothBackend.startAutoReconnect();
    }
    if (audio != null) {
      updateHeadphones();
      handler.removeCallbacks(freshRouteReconcile);
      handler.postDelayed(freshRouteReconcile, 5500);
      audio.setVisible(true);
      if (player.screen == Player.BLUETOOTH) openBluetooth();
      if (player.screen == Player.SETTINGS) checkForUpdate();
      view.refresh(0);
    }
  }

  @Override
  protected void onPause() {
    super.onPause();
    activityVisible = false;
    if (bluetoothBackend != null) bluetoothBackend.stopAutoReconnect();
    if (settingsUpdates != null) settingsUpdates.cancel();
    handler.removeCallbacks(holdMenu);
    handler.removeCallbacks(holdCenter);
    centerDown = false;
    centerHeld = false;
    centerKey = -1;
    menuDown = false;
    held = false;
    if (bluetooth != null) bluetooth.pause();
    if (audio != null) {
      audio.setVisible(false);
      audio.tick();
      player.checkpoint();
    }
  }

  @Override
  protected void onStop() {
    handler.removeCallbacks(routeRefresh);
    handler.removeCallbacks(freshRouteReconcile);
    super.onStop();
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    if (updater == null || !updater.onActivityResult(requestCode, resultCode, data))
      super.onActivityResult(requestCode, resultCode, data);
  }

  @Override
  protected void onDestroy() {
    destroyed = true;
    handler.removeCallbacksAndMessages(null);
    unregisterReceiver(batteryReceiver);
    unregisterReceiver(noisyReceiver);
    if (bluetooth != null) bluetooth.close();
    if (updater != null) updater.close();
    if (audio != null) {
      audio.tick();
      player.checkpoint();
      audio.setListener(null);
      audio.release();
      audio = null;
    }
    if (firmware) restoreSystemFeedback();
    super.onDestroy();
  }
}
