package app.mixtape.y1;

import android.app.Activity;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothDevice;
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
import app.mixtape.y1.Controls.Press;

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
  private boolean resumed;
  private final Runnable routeClock = new Runnable() {
    public void run() {
      if (audio == null) return;
      if (player.routes.visible() || player.recordingPlaying() || player.speaking) updateHeadphones();
      handler.postDelayed(this, 250);
    }
  };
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
  private boolean playDown, playHeld, playInSelector, playDuringRecovery, centerInSelector;
  private final Runnable holdPlay = new Runnable() {
    public void run() {
      if (!playDown) return;
      playHeld = true;
      audio.tick();
      player.holdPlay();
      view.refresh(0);
    }
  };
  private final Runnable holdCenter =
      new Runnable() {
        public void run() {
          if (!firmware || !centerDown) return;
          centerHeld = true;
          stopAndSave();
          // Mixtape uses Android 4.2's system shutdown without a second confirmation.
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
          updateHeadphones();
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
            audio.refreshVolume();
            player.holdMenu();
            checkForUpdate();
            view.refresh(0);
          } else if (player.adjustingLimit() && !player.selector.visible()) {
            held = true;
            audio.tick();
            updateHeadphones();
            player.holdMenu();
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
            int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
            int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
            boolean charging = plugged > 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
            view.battery(percent, charging);
            // Missing plug data still suppresses warnings, but isn't proof of external power.
            player.batteryStatus(percent, charging || plugged < 0);
            view.refresh(0);
          }
        }
      };

  // API 17 firmware can publish this hidden broadcast. Always re-read the mixer.
  private static final String VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
  private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
    public void onReceive(Context context, Intent intent) {
      if (audio == null || intent == null) return;
      String action = intent.getAction();
      if (VOLUME_CHANGED.equals(action)) {
        audio.refreshVolume();
        view.refresh(0);
      } else if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(action)) {
        HeadphoneRoute.state.noteNoisyAt(android.os.SystemClock.elapsedRealtime());
        routeLost();
      } else if (Intent.ACTION_HEADSET_PLUG.equals(action)) {
        int state = intent.getIntExtra("state", -1);
        if (state != 0 && state != 1) return;
        boolean lost = HeadphoneRoute.state.noteWired(state == 1);
        if (lost && !isInitialStickyBroadcast()) routeLost();
        else {
          updateHeadphones();
          if (state == 1) scheduleRouteRefresh();
        }
      } else if (android.bluetooth.BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
        updateHeadphones();
        scheduleRouteRefresh();
      } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
        updateHeadphones();
        if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON)
          player.routes.bluetoothOn();
        scheduleRouteRefresh();
      } else if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(action)) {
        int previous = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1);
        int current = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1);
        if (current == BluetoothProfile.STATE_CONNECTED) {
          HeadphoneRoute.state.noteBluetooth(true);
          updateHeadphones();
          scheduleRouteRefresh();
        } else if (HeadphoneRoute.bluetoothLoss(previous, current)) {
          // The old device can report loss after its replacement is already routed.
          BluetoothDevice lost = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
          String address = lost == null ? null : lost.getAddress();
          String live = HeadphoneRoute.key(MixtapeActivity.this, bluetoothBackend);
          if (address != null && !address.isEmpty() && live.startsWith("bt:")
              && live.length() > 3 && !live.equalsIgnoreCase("bt:" + address)) {
            updateHeadphones();
            scheduleRouteRefresh();
            return;
          }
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
    updateHeadphones();
    scheduleRouteRefresh();
  }

  private void updateHeadphones() {
    if (player == null || audio == null) return;
    MediaRoute.Output output = HeadphoneRoute.output(this);
    String key = HeadphoneRoute.key(output, bluetoothBackend);
    player.jack = HeadphoneRoute.jackState;
    player.bluetoothAudio = HeadphoneRoute.bluetoothState;
    long now = android.os.SystemClock.elapsedRealtime();
    if (bluetoothBackend != null) {
      bluetoothBackend.refreshRouting();
      player.routes.availability(HeadphoneRoute.plugged(), bluetoothBackend.paired(), now);
    }
    if (!player.routes.managed()) {
      if (splash) return;
      player.routes.startup(key, now);
    } else {
      if (player.recordingPlaying() && !player.routes.detected().equals(key)) audio.tick();
      player.routes.observe(key, now);
    }
    audio.refreshVolume();
    if (view != null) {
      view.setOutput(output);
      view.refresh(0);
    }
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
    if (player.selector.visible()) {
      String choice = player.selector.choice();
      if (player.routes.reconnecting()) player.routes.back();
      HeadphoneRoute.reconcileExplicitPlay(this);
      updateHeadphones();
      if (choice.equals(player.selector.choice())) player.center();
      return;
    }
    if (player.screen == Player.BLUETOOTH) {
      bluetooth.center();
      if (player.screen == Player.SETTINGS) checkForUpdate();
      return;
    }
    int screen=player.screen;
    if (screen == Player.PLAYBACK) HeadphoneRoute.reconcileExplicitPlay(this);
    if (screen == Player.SHELF || screen == Player.PLAYBACK || screen == Player.DETAIL)
      updateHeadphones();
    if (screen == Player.SHELF || screen == Player.PLAYBACK || screen == Player.DETAIL
        || (screen == Player.SETTINGS && (player.focusedSetting() == Player.Choice.BLUETOOTH
            || player.focusedSetting() == Player.Choice.SPEAKER))) audio.tick();
    if (player.diagnostics) updateHeadphones();
    if (screen == Player.SETTINGS) settingsUpdates.center(owner(), updateFailure);
    else player.center();
    if (player.screen == Player.PLAYBACK && player.headphonesRequired) scheduleRouteRefresh();
    if (screen != Player.BLUETOOTH && player.screen == Player.BLUETOOTH) openBluetooth();
  }

  private void navigateBack() {
    if (player.selector.visible()) { player.menu(); return; }
    int previousScreen = player.screen;
    if (player.screen == Player.BLUETOOTH) {
      if (bluetooth.back()) {
        if (player.screen == Player.SETTINGS) checkForUpdate();
        return;
      }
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
      view = new MixtapeView(this, player);
      player.settings.openAndroid = new Runnable() {
        public void run() {
          try {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
          } catch (RuntimeException unavailable) {
            Toast.makeText(MixtapeActivity.this, "Settings unavailable", Toast.LENGTH_SHORT).show();
          }
        }
      };
      settingsUpdates = new SettingsUpdates(player, updater,
          new Runnable() { public void run() { view.refresh(0); } });
      bluetoothBackend = new Y1Bluetooth(this);
      player.routes.bind(bluetoothBackend);
      audio.identity = bluetoothBackend;
      bluetoothBackend.watch(freshRouteReconcile);
      handler.postDelayed(routeClock, 250);
      bluetooth = new BluetoothMenu(bluetoothBackend,
          new Runnable() { public void run() { view.refreshBluetooth(); } },
          new Runnable() { public void run() { openSystemBluetoothSettings(); } }, player);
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
    routes.addAction(VOLUME_CHANGED);
    routes.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
    routes.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
    routes.addAction(android.bluetooth.BluetoothDevice.ACTION_BOND_STATE_CHANGED);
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

  private final MediaButtons.Listener accessory = new MediaButtons.Listener() {
    public void accept(Player.Command command) {
      if (audio == null || destroyed) return;
      audio.tick();
      if (command != Player.Command.PAUSE) {
        if (!player.routes.managed()) return;
        boolean switching = player.routes.visible();
        updateHeadphones();
        if (switching) return;
      }
      player.accessory(command, android.os.SystemClock.elapsedRealtime());
      view.refresh(0);
    }
  };

  private void stopAndSave() {
    MediaButtons.release(this, accessory);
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

  private int wheelDirection(int key, KeyEvent event) {
    return Y1Keys.wheel(key, event.getScanCode());
  }

  @Override
  public boolean onKeyDown(int key, KeyEvent event) {
    if (audio == null) return true;
    boolean warning = player.batteryWarningVisible;
    Press button = Controls.key(key, event.getScanCode());
    Press action = button.accept(player);
    if (action == Press.IGNORED) return true;
    if (warning) view.refresh(0);
    if (firmware && button == Press.CENTER) {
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
        centerInSelector = player.selector.visible();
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
        if (holdScreen == Player.HOME || (holdScreen == Player.SETTINGS && (!player.adjusting || player.adjustingLimit())))
          handler.postDelayed(holdMenu, 3000);
      }
      return true;
    }
    if (menuDown) {
      handler.removeCallbacks(holdMenu);
      held = true;
    }
    if (action == Press.OTHER) return super.onKeyDown(key, event);
    wake();
    if (button == Press.PLAY) {
      if (!playDown && event.getRepeatCount() == 0) {
        playDuringRecovery = player.routes.reconnecting();
        playDown = true;
        playInSelector = player.selector.visible();
        playHeld = false;
        handler.postDelayed(holdPlay, 1500);
      }
      return true;
    }
    return dispatchPress(action, event.getRepeatCount() == 0);
  }

  private boolean dispatchPress(Press action, boolean first) {
    int screen = player.screen, home = player.home, selected = player.selected, detailSelected = player.detailSelected;
    if (screen == Player.SETTINGS && player.adjustingVolume())
      audio.refreshVolume();
    if (action.wheel()) {
      if (player.selector.visible()) player.wheel(action.direction);
      else if (screen == Player.BLUETOOTH) bluetooth.wheel(action.direction);
      else if (screen == Player.SETTINGS) settingsUpdates.wheel(action.direction);
      else player.wheel(action.direction);
    } else if (first) {
      if (action == Press.CENTER) selectCurrent();
      else {
        if (screen == Player.PLAYBACK) audio.tick();
        if (action.direction != 0) player.skip(action.direction);
        else {
          player.playPause();
          if (player.headphonesRequired) scheduleRouteRefresh();
        }
      }
    }
    view.refresh(action.direction);
    scheduleDwell(screen, home, selected, detailSelected);
    return true;
  }

  @Override
  public boolean onKeyUp(int key, KeyEvent event) {
    if (audio == null) return true;
    if (key == Y1Keys.PLAY) {
      handler.removeCallbacks(holdPlay);
      boolean shortPress = playDown && !playHeld && !event.isCanceled();
      playDown = false;
      if (shortPress) {
        HeadphoneRoute.reconcileExplicitPlay(this);
        updateHeadphones();
        if (!playDuringRecovery && playInSelector == player.selector.visible() && !player.routes.reconnecting())
          dispatchPress(Press.PLAY.accept(player), true);
      }
      return true;
    }
    if (firmware && (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER)) {
      if (key != centerKey) return true;
      handler.removeCallbacks(holdCenter);
      if (centerDown && !centerHeld && !event.isCanceled()
          && centerInSelector == player.selector.visible()) {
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

    if (audio != null) MediaButtons.listen(this, accessory);
    if (audio != null) {
      updateHeadphones();
      if (resumed && player.routes.managed()) {
        player.routes.wake(player.routes.detected(), android.os.SystemClock.elapsedRealtime());
        handler.removeCallbacks(dwell);
      }
      resumed = true;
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
    handler.removeCallbacks(holdPlay);
    playDown = false;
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
    if (bluetoothBackend != null) bluetoothBackend.release();
    MediaButtons.release(this, accessory);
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
