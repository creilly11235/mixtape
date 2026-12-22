package app.mixtape.y1;

import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Android 4.2 classic Bluetooth. All public methods and callbacks run on the main thread. */
public final class Y1Bluetooth implements BluetoothMenu.RememberingRadio {
  private final Context context;
  private final BluetoothAdapter adapter;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final Map<String, BluetoothDevice> found = new LinkedHashMap<String, BluetoothDevice>();
  private BluetoothMenu menu;
  private BluetoothProfile profile;
  private boolean registered, requesting, ownsDiscovery;
  private String pendingAction, pendingId;
  private Runnable pendingTimeout;
  private int generation;
  private final Runnable refreshProfile = new Runnable() {
    public void run() {
      if (menu == null) return;
      if (Build.VERSION.SDK_INT == 17 && adapter != null && adapter.isEnabled()) update();
      if (menu != null) main.postDelayed(this, 1000);
    }
  };

  public Y1Bluetooth(Context context) {
    this.context = context.getApplicationContext();
    adapter = BluetoothAdapter.getDefaultAdapter();
  }


  // The watcher lives for the activity's resumed lifetime, independent of the menu.
  private boolean autoWatching, autoSuppressed, autoRequesting;
  private int autoGeneration;
  private BluetoothProfile autoProfile;
  private Runnable autoTimeout;
  private static final String AUTO_PREFS = "y1_bluetooth_private";
  private static final String LAST_DEVICE = "last_a2dp_device";

  @Override public void rememberConnected(String id) {
    if (autoSuppressed || id == null) return;
    context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE).edit()
        .putString(LAST_DEVICE, id).apply();
  }

  private final BroadcastReceiver autoReceiver = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent intent) {
      if (!autoWatching || intent == null) return;
      try {
        String action = intent.getAction();
        if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(action)) {
          BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
          if (d != null && d.getAddress() != null && intent.getIntExtra(
              BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED)
            rememberConnected(d.getAddress());
        } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)
            && intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) {
          attemptAutoReconnect();
        }
      } catch (RuntimeException ignored) { }
    }
  };

  // Take a snapshot on resume or radio power-up. Otherwise use the A2DP event directly.
  boolean audioConnected() {
    return audioConnected(BluetoothAdapter.ERROR);
  }

  boolean audioConnected(int broadcastState) {
    if (adapter == null) return false;
    try {
      int state = broadcastState == BluetoothAdapter.ERROR
          ? adapter.getProfileConnectionState(BluetoothProfile.A2DP) : broadcastState;
      return HeadphoneRoute.showBluetooth(adapter.isEnabled(), state);
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  public void startAutoReconnect() {
    if (autoWatching || adapter == null) return;
    autoWatching = true;
    ++autoGeneration;
    try {
      IntentFilter filter = new IntentFilter();
      filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
      filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
      context.registerReceiver(autoReceiver, filter);
      // An open menu at resume is waiting for a user-selected pair, which
      // takes precedence over reconnecting the last remembered device.
      if (menu == null) attemptAutoReconnect();
      else refreshMenu();
    } catch (RuntimeException error) { autoWatching = false; }
  }

  public void stopAutoReconnect() {
    if (!autoWatching) return;
    autoWatching = false;
    main.removeCallbacks(refreshProfile);
    cancelAutoRequest();
    try { context.unregisterReceiver(autoReceiver); } catch (RuntimeException ignored) { }
  }

  private void cancelAutoRequest() {
    ++autoGeneration;
    if (autoTimeout != null) main.removeCallbacks(autoTimeout);
    autoTimeout = null;
    autoRequesting = false;
    if (autoProfile != null && adapter != null)
      try { adapter.closeProfileProxy(BluetoothProfile.A2DP, autoProfile); } catch (RuntimeException ignored) { }
    autoProfile = null;
  }

  private void suppressAutoReconnect() {
    autoSuppressed = true;
    cancelAutoRequest();
  }

  private void attemptAutoReconnect() {
    if (!autoWatching || autoSuppressed || autoRequesting || adapter == null || pendingAction != null) return;
    try {
      if (!adapter.isEnabled() || Build.VERSION.SDK_INT != 17) return;
      final String id = context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE).getString(LAST_DEVICE, null);
      final BluetoothDevice target = device(id);
      final int request = ++autoGeneration;
      autoRequesting = true;
      autoTimeout = new Runnable() { public void run() {
        if (request == autoGeneration) cancelAutoRequest();
      }};
      main.postDelayed(autoTimeout, 10000);
      boolean accepted = adapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
        @Override public void onServiceConnected(int id, BluetoothProfile proxy) {
          if (request != autoGeneration || !autoWatching || autoSuppressed || id != BluetoothProfile.A2DP) {
            try { adapter.closeProfileProxy(id, proxy); } catch (RuntimeException ignored) { }
            return;
          }
          autoProfile = proxy;
          try {
            boolean busy = pendingAction != null || !adapter.isEnabled();
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) for (BluetoothDevice d : bonded) {
              int state = proxy.getConnectionState(d);
              if (state != BluetoothProfile.STATE_DISCONNECTED) busy = true;
              if (state == BluetoothProfile.STATE_CONNECTED) rememberConnected(d.getAddress());
            }
            if (BluetoothMenu.shouldAutoConnect(autoWatching, autoSuppressed, pendingAction != null, adapter.isEnabled(), busy, target != null && target.getBondState() == BluetoothDevice.BOND_BONDED))
              invoke(proxy, "connect", new Class<?>[] {BluetoothDevice.class}, new Object[] {target});
          } catch (RuntimeException ignored) { }
          cancelAutoRequest();
        }
        @Override public void onServiceDisconnected(int id) {
          if (request == autoGeneration) cancelAutoRequest();
        }
      }, BluetoothProfile.A2DP);
      if (!accepted) cancelAutoRequest();
    } catch (RuntimeException ignored) { cancelAutoRequest(); }
  }

  private final BroadcastReceiver receiver = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent intent) {
      if (menu == null || intent == null) return;
      try {
      String action = intent.getAction();
      if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) ownsDiscovery = false;
      if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action) && "pair".equals(pendingAction)) {
        BluetoothDevice changed = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (changed != null && changed.getAddress().equals(pendingId)
            && intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) == BluetoothDevice.BOND_NONE
            && intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, -1) == BluetoothDevice.BOND_BONDING)
          failPending("Pairing failed or was canceled");
      }
      if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(action) && "connect".equals(pendingAction)) {
        BluetoothDevice changed = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (changed != null && changed.getAddress().equals(pendingId)
            && intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_DISCONNECTED
            && intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1) == BluetoothProfile.STATE_CONNECTING)
          failPending("Audio connection failed");
      }
      if (BluetoothDevice.ACTION_FOUND.equals(action) || BluetoothDevice.ACTION_NAME_CHANGED.equals(action)
          || BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device != null && device.getAddress() != null) found.put(device.getAddress(), device);
      }
      if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action) && adapter != null) {
        if (adapter.isEnabled()) requestProfile();
        else if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_OFF) {
          ++generation;
          clearPending();
          requesting = false;
          if (profile != null) try { adapter.closeProfileProxy(BluetoothProfile.A2DP, profile); } catch (RuntimeException ignored) {}
          profile = null;
          found.clear();
        }
      }
      update();
      } catch (RuntimeException error) { failPending("Bluetooth status unavailable"); }
    }
  };

  @Override public void start(BluetoothMenu target) {
    if (target == null) throw new IllegalArgumentException("menu required");
    close();
    menu = target;
    ++generation;
    if (adapter == null) { update(); return; }
    try {
      IntentFilter filter = new IntentFilter();
      filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
      filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
      filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
      filter.addAction(BluetoothDevice.ACTION_FOUND);
      filter.addAction(BluetoothDevice.ACTION_NAME_CHANGED);
      filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
      filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
      context.registerReceiver(receiver, filter);
      registered = true;
      refreshMenu();
    } catch (RuntimeException error) {
      message("Bluetooth unavailable");
      update();
    }
  }

  private void refreshMenu() {
    main.removeCallbacks(refreshProfile);
    main.postDelayed(refreshProfile, 1000);
    if (adapter.isEnabled()) requestProfile();
    update();
  }

  private void requestProfile() {
    if (menu == null || adapter == null || profile != null || requesting) return;
    final int request = generation;
    requesting = true;
    try {
      boolean accepted = adapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
        @Override public void onServiceConnected(int id, BluetoothProfile proxy) {
          if (request != generation || menu == null || id != BluetoothProfile.A2DP) {
            try { adapter.closeProfileProxy(id, proxy); } catch (RuntimeException ignored) {}
            return;
          }
          requesting = false;
          try { profile = proxy; update(); }
          catch (RuntimeException error) { profile = null; failPending("Audio profile unavailable"); }
        }
        @Override public void onServiceDisconnected(int id) {
          if (request != generation || menu == null) return;
          try {
            requesting = false;
            profile = null;
            if ("pair".equals(pendingAction)) requestProfile();
            update();
          } catch (RuntimeException error) { failPending("Audio profile unavailable"); }
        }
      }, BluetoothProfile.A2DP);
      if (!accepted) { requesting = false; message("Audio profile unavailable"); }
    } catch (RuntimeException error) {
      requesting = false;
      message("Audio profile unavailable");
    }
  }

  private void update() {
    if (menu == null) return;
    boolean enabled = false, scanning = false;
    List<BluetoothMenu.Device> devices = new ArrayList<BluetoothMenu.Device>();
    try {
      enabled = adapter != null && adapter.isEnabled();
      if (enabled) {
        scanning = adapter.isDiscovering();
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        if (bonded != null) for (BluetoothDevice device : bonded)
          if (device.getAddress() != null) found.put(device.getAddress(), device);
        for (BluetoothDevice device : found.values()) {
          String id = device.getAddress();
          boolean paired = device.getBondState() == BluetoothDevice.BOND_BONDED;
          boolean connected = profile != null && profile.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED;
          String name = device.getName();
          devices.add(new BluetoothMenu.Device(id, name == null || name.length() == 0 ? id : name, paired, connected));
        }
        Collections.sort(devices, new Comparator<BluetoothMenu.Device>() {
          @Override public int compare(BluetoothMenu.Device a, BluetoothMenu.Device b) {
            int order = a.name.compareToIgnoreCase(b.name);
            return order != 0 ? order : a.id.compareTo(b.id);
          }
        });
      }
    } catch (RuntimeException error) {
      message("Could not read Bluetooth status");
    }
    String completedAction = null;
    if (pendingAction != null) {
      BluetoothDevice pendingDevice = found.get(pendingId);
      try {
        boolean done = ("on".equals(pendingAction) && enabled)
            || ("off".equals(pendingAction) && !enabled)
            || ("pair".equals(pendingAction) && audioReady() && pendingDevice != null
                && pendingDevice.getBondState() == BluetoothDevice.BOND_BONDED)
            || ("forget".equals(pendingAction) && (pendingDevice == null || pendingDevice.getBondState() == BluetoothDevice.BOND_NONE))
            || ("connect".equals(pendingAction) && pendingDevice != null && profile != null && profile.getConnectionState(pendingDevice) == BluetoothProfile.STATE_CONNECTED)
            || ("disconnect".equals(pendingAction) && pendingDevice != null && profile != null && profile.getConnectionState(pendingDevice) == BluetoothProfile.STATE_DISCONNECTED);
        if (done) { completedAction = pendingAction; clearPending(); }
      } catch (RuntimeException error) { failPending("Bluetooth status unavailable"); }
    }
    if (menu == null) return;
    if ("on".equals(completedAction)) attemptAutoReconnect();
    final BluetoothMenu target = menu;
    final int request = generation;
    final boolean availableResult = adapter != null, enabledResult = enabled, scanningResult = scanning;
    final List<BluetoothMenu.Device> snapshot = devices;
    if (Looper.myLooper() == Looper.getMainLooper()) target.update(availableResult, enabledResult, scanningResult, snapshot);
    else main.post(new Runnable() { public void run() {
      if (request == generation && menu == target) target.update(availableResult, enabledResult, scanningResult, snapshot);
    }});
  }

  private void message(final String value) {
    final BluetoothMenu target = menu;
    final int request = generation;
    if (target == null) return;
    if (Looper.myLooper() == Looper.getMainLooper()) target.message(value);
    else main.post(new Runnable() { public void run() {
      if (request == generation && menu == target) target.message(value);
    }});
  }

  private void clearPending() {
    if (pendingTimeout != null) main.removeCallbacks(pendingTimeout);
    pendingTimeout = null; pendingAction = null; pendingId = null;
  }

  private void failPending(String reason) {
    String action = pendingAction, id = pendingId;
    clearPending();
    if ("pair".equals(action) && menu != null) menu.pairingFailed(id, reason);
    else message(reason);
  }

  private void beginPending(final String action, String id, long timeoutMs) {
    clearPending();
    pendingAction = action; pendingId = id;
    final int request = generation;
    pendingTimeout = new Runnable() { public void run() {
      if (request == generation && action.equals(pendingAction)) { update(); if (action.equals(pendingAction)) failPending("Bluetooth " + action + " timed out"); }
    }};
    main.postDelayed(pendingTimeout, timeoutMs);
  }

  @Override public void power(boolean on) {
    if (!on) suppressAutoReconnect();
    else autoSuppressed = false;
    if (menu == null || adapter == null) { message("Bluetooth unavailable"); return; }
    try {
      if (adapter.isEnabled() == on) { update(); return; }
      if (!on) stopScan();
      if (!(on ? adapter.enable() : adapter.disable())) message("Bluetooth power request failed");
      else beginPending(on ? "on" : "off", null, 30000);
      update();
    } catch (RuntimeException error) { message("Bluetooth power request failed"); }
  }

  @Override public void scan() {
    if (menu == null || adapter == null) return;
    try {
      if (!adapter.isEnabled()) { message("Turn Bluetooth on first"); return; }
      if (!adapter.isDiscovering()) {
        found.clear();
        if (!adapter.startDiscovery()) message("Discovery could not start");
        else ownsDiscovery = true;
      }
      update();
    } catch (RuntimeException error) { message("Discovery could not start"); }
  }

  @Override public void stopScan() {
    if (adapter == null) return;
    try { if (ownsDiscovery && adapter.isDiscovering()) adapter.cancelDiscovery(); ownsDiscovery = false; }
    catch (RuntimeException error) { message("Discovery could not stop"); }
    update();
  }

  private BluetoothDevice device(String id) {
    if (adapter == null || id == null || !BluetoothAdapter.checkBluetoothAddress(id)) return null;
    try { return adapter.getRemoteDevice(id); }
    catch (RuntimeException error) { return null; }
  }

  private boolean invoke(Object object, String method, Class<?>[] types, Object[] args) {
    try {
      Method call = object.getClass().getMethod(method, types);
      Object result = call.invoke(object, args);
      return Boolean.TRUE.equals(result);
    } catch (Exception error) { return false; }
  }

  @Override public void pair(String id) {
    cancelAutoRequest(); autoSuppressed = false;
    if (menu == null) return;
    if (Build.VERSION.SDK_INT != 17) {
      menu.pairingFailed(id, "Pairing supported only on Y1 Android 4.2");
      return;
    }
    BluetoothDevice device = device(id);
    if (device == null) { menu.pairingFailed(id, "Device unavailable"); return; }
    stopScan();
    if (!invoke(device, "createBond", new Class<?>[0], new Object[0]))
      menu.pairingFailed(id, "Pairing request failed");
    else beginPending("pair", id, 120000);
    update();
  }

  @Override public boolean audioReady() { return profile != null; }

  private void profileAction(String id, String operation) {
    if (menu == null) return;
    if (Build.VERSION.SDK_INT != 17) { message("Audio connection supported only on Y1 Android 4.2"); return; }
    BluetoothDevice device = device(id);
    if (device == null) { message("Device unavailable"); return; }
    if (profile == null) { requestProfile(); message("Audio profile not ready"); return; }
    stopScan();
    if (!invoke(profile, operation, new Class<?>[] {BluetoothDevice.class}, new Object[] {device}))
      message("Audio " + operation + " request failed");
    else beginPending(operation, id, 30000);
    update();
  }

  @Override public void connect(String id) { cancelAutoRequest(); autoSuppressed = false; profileAction(id, "connect"); }
  @Override public void disconnect(String id) { suppressAutoReconnect(); profileAction(id, "disconnect"); }

  /** Caller must obtain the user's confirmation before invoking forget. */
  @Override public void forget(String id) {
    suppressAutoReconnect();
    if (id != null && id.equals(context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE).getString(LAST_DEVICE, null)))
      context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE).edit().remove(LAST_DEVICE).apply();
    if (menu == null) return;
    if (Build.VERSION.SDK_INT != 17) { message("Forget supported only on Y1 Android 4.2"); return; }
    BluetoothDevice device = device(id);
    if (device == null) { message("Device unavailable"); return; }
    if (!invoke(device, "removeBond", new Class<?>[0], new Object[0])) message("Forget request failed");
    else beginPending("forget", id, 30000);
    update();
  }

  @Override public void close() {
    main.removeCallbacks(refreshProfile);
    ++generation;
    clearPending();
    if (adapter != null) {
      try { if (ownsDiscovery && adapter.isDiscovering()) adapter.cancelDiscovery(); } catch (RuntimeException ignored) {}
      if (profile != null) try { adapter.closeProfileProxy(BluetoothProfile.A2DP, profile); } catch (RuntimeException ignored) {}
    }
    profile = null;
    requesting = false;
    ownsDiscovery = false;
    if (registered) try { context.unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
    registered = false;
    found.clear();
    menu = null;
  }
}
