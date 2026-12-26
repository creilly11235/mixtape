package app.mixtape.y1;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothA2dp;
import android.content.Intent;
import android.content.BroadcastReceiver;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.*;

/** Run the real activity's key handlers with the simulator's clock, media, and radio. */
public final class AndroidHost {
  private final Engine engine;
  private final Handler handler = new Handler();
  private final MixtapeActivity activity = new MixtapeActivity();

  // Supply the dependencies normally bound by Android's onCreate. Only send real
  // key events to the activity and observe the same output state as the CLI.
  private void bind(String name, Object dependency) throws Exception {
    Field field = MixtapeActivity.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(activity, dependency);
  }

  AndroidHost(Path root) throws Exception {
    engine = new Engine(root);
    activity.music.mask = 8;
    activity.music.index = 10;
    AudioOutput audio = new AudioOutput(activity, root.toFile());
    audio.bind(engine.player);
    bind("handler", handler);
    bind("audio", audio);
    bind("player", engine.player);
    bind("view", new MixtapeView(activity));
    bind("bluetooth", engine.bluetooth);
    bind("settingsUpdates", new SettingsUpdates(engine.player, new Updates(), () -> {}));
    bind("firmware", true);
  }

  private void liveBluetooth(String address) throws Exception {
    BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
    adapter.devices.clear();
    adapter.devices.add(new BluetoothDevice(address));
    adapter.profile = new BluetoothRoutingTest();
    Y1Bluetooth radio = new Y1Bluetooth(activity);
    radio.watch(() -> {});
    bind("bluetoothBackend", radio);
    activity.music.mask = 128;
  }

  void event(String command) throws Exception {
    String[] args = command.split(" ");
    switch (args[0]) {
      case "wired" -> {
        activity.music.mask = args[1].equals("on") ? 8 : 2;
        engine.command(command);
      }
      case "connected", "lost" -> {
        if (args[0].equals("connected")) liveBluetooth(args[1]);
        boolean lost = args[0].equals("lost");
        Intent intent = new Intent(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
            args.length == 2 ? new BluetoothDevice(args[1]) : null)
            .putExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE,
                lost ? BluetoothProfile.STATE_CONNECTED : BluetoothProfile.STATE_CONNECTING)
            .putExtra(BluetoothProfile.EXTRA_STATE,
                lost ? BluetoothProfile.STATE_DISCONNECTED : BluetoothProfile.STATE_CONNECTED);
        Field field = MixtapeActivity.class.getDeclaredField("noisyReceiver");
        field.setAccessible(true);
        ((BroadcastReceiver) field.get(activity)).onReceive(activity, intent);
      }
      case "lateNoisy" -> {
        liveBluetooth("test");
        HeadphoneRoute.output(activity);
        HeadphoneRoute.state.noteNoisyAt(SystemClock.now);
        SystemClock.now += 2000;
      }
      case "down" -> activity.onKeyDown(Y1Keys.PLAY, new KeyEvent(0, false));
      case "up" -> activity.onKeyUp(Y1Keys.PLAY, new KeyEvent(0, false));
      case "key", "cancel", "repeat" -> {
        int key = Integer.parseInt(args[1]);
        int scan = args.length == 3 ? Integer.parseInt(args[2]) : 0;
        if (!activity.onKeyDown(key, new KeyEvent(scan, false))
            || (args[0].equals("repeat") && !activity.onKeyDown(key, new KeyEvent(0, key, 1)))
            || !activity.onKeyUp(key, new KeyEvent(scan, args[0].equals("cancel"))))
          throw new AssertionError(command + " not consumed");
      }
      case "tick" -> handler.advance(engine.now + Integer.parseInt(args[1]), engine::advance);
      default -> engine.command(command);
    }
    System.out.println(Twin.json(engine.state()));
  }

  public static void main(String[] args) throws Exception {
    AndroidHost host = new AndroidHost(Path.of(args[0]));
    BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
    for (String line; (line = input.readLine()) != null;) host.event(line);
  }
}
