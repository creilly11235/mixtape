package app.mixtape.y1;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Platform-independent wheel menu. Radio callbacks must arrive on the main thread. */
public final class BluetoothMenu {
  public interface Radio {
    void start(BluetoothMenu menu);
    void close();
    void power(boolean on);
    void scan();
    void stopScan();
    void pair(String id);
    boolean audioReady();
    void connect(String id);
    void disconnect(String id);
    void forget(String id);
  }

  public interface RestartableRadio extends Radio {
    void restart();
  }

  public interface RememberingRadio extends Radio {
    void rememberConnected(String id);
  }

  public static final class Device {
    public final String id, name;
    public final boolean bonded, connected;
    public Device(String id, String name, boolean bonded, boolean connected) {
      this.id = id;
      this.name = name;
      this.bonded = bonded;
      this.connected = connected;
    }
  }

  private static final int MAIN = 0, DEVICE = 1, FORGET = 2, POWER_OFF = 3;
  private static final String[] PICTURES = {"Headphones", "Earbuds", "Car", "Speaker"};
  private final Player player;
  private String name, art;
  private boolean cable;
  private final Radio radio;
  private final Runnable redraw, systemSettings;
  private final List<Device> devices = new ArrayList<Device>();
  private final List<Item> items = new ArrayList<Item>();
  private int page = MAIN, selected;
  private String error = "", errorKey;
  private String activeId, status = "", pending = "", pendingId;
  private String disconnecting;
  private boolean discoveryStarted;
  private boolean available, enabled, scanning, opened, pausedForPairing;

  private static final class Item {
    final String key, label, detail;
    Item(String key, String label, String detail) {
      this.key = key; this.label = label; this.detail = detail;
    }
  }

  public BluetoothMenu(Radio radio, Runnable redraw, Runnable systemSettings) {
    this(radio, redraw, systemSettings, null);
  }

  public BluetoothMenu(Radio radio, Runnable redraw, Runnable systemSettings, Player player) {
    this.player = player;
    if (radio == null || redraw == null || systemSettings == null) throw new IllegalArgumentException();
    this.radio = radio; this.redraw = redraw; this.systemSettings = systemSettings;
    rebuild(null);
  }

  private String forgetOnOpen;
  private boolean fromProfile;

  public void open() {
    if (pausedForPairing) {
      pausedForPairing = false;
      connectPairedDevice();
      return;
    }
    if (opened) return;
    forgetOnOpen = player == null ? null : player.settings.takeForget();
    fromProfile = forgetOnOpen != null;
    error = "";
    discoveryStarted = false;
    opened = true; page = MAIN; activeId = null; status = ""; rebuild(null); redraw.run();
    radio.start(this);
  }

  // Android can pause the activity while it asks the user to approve a bond.
  // Keep observing the target, but defer the audio request until we return.
  public void pause() {
    if (pending.equals("pair")) pausedForPairing = true;
    else close();
  }

  private boolean presetsSaved;

  private void connectPairedDevice() {
    if (!pending.equals("pair")) return;
    Device target = device(pendingId);
    if (target == null || !target.bonded) return;
    if (!presetsSaved) {
      savePresets(target);
      presetsSaved = true;
    }
    if (pausedForPairing || !radio.audioReady()) return;
    pending = target.connected ? "" : "connect";
    status = target.connected ? "Connected" : "Connecting…";
    redraw.run();
    if (!target.connected) connect(target);
    else if (radio instanceof RememberingRadio)
      ((RememberingRadio) radio).rememberConnected(target.id);
  }

  private void connect(Device target) {
    status = "Connecting…";
    pendingId = target.id;
    for (Device other : devices) if (other.connected && !other.id.equals(target.id)) {
      pending = "switch";
      disconnecting = other.id;
      redraw.run();
      radio.disconnect(other.id);
      return;
    }
    pending = "connect";
    redraw.run();
    radio.connect(target.id);
  }

  public void close() {
    if (!opened) return;
    pausedForPairing = false;
    forgetOnOpen = null;
    opened = false; page = MAIN; activeId = null; status = ""; pending = ""; pendingId = null; radio.close();
  }

  public void update(boolean available, boolean enabled, boolean scanning, List<Device> incoming) {
    if (!opened) return;
    String focus = focusedKey();
    this.available = available; this.enabled = available && enabled; this.scanning = this.enabled && scanning;
    Map<String, Device> unique = new LinkedHashMap<String, Device>();
    if (incoming != null) for (Device d : incoming)
      if (d != null && d.id != null && !d.id.isEmpty() && !unique.containsKey(d.id)) unique.put(d.id, d);
    devices.clear(); devices.addAll(unique.values());
    Collections.sort(devices, new Comparator<Device>() {
      public int compare(Device a, Device b) {
        int x = a.connected ? 0 : a.bonded ? 1 : 2;
        int y = b.connected ? 0 : b.bonded ? 1 : 2;
        if (x != y) return x - y;
        int name = displayName(a).compareToIgnoreCase(displayName(b));
        return name != 0 ? name : a.id.compareTo(b.id);
      }
    });
    if (!this.enabled && pending.equals("pair")) {
      pairingFailed(pendingId, "Bluetooth unavailable");
      if (!opened) return;
    }
    if (forgetOnOpen != null) {
      Device target = device(forgetOnOpen);
      forgetOnOpen = null;
      if (this.enabled && target != null && target.bonded) {
        page = FORGET;
        activeId = target.id;
        focus = null;
      } else {
        fromProfile = false;
        errorKey = "power";
        error = status = this.enabled ? "Device unavailable" : "Turn Bluetooth on";
      }
    }
    Device pendingDevice = device(pendingId);
    if (pending.equals("switch")) {
      Device prior = device(disconnecting);
      if (!this.enabled || pendingDevice == null || !pendingDevice.bonded) {
        pending = "";
        errorKey = "connect";
        error = status = "Check the device";
      } else if (pendingDevice.connected) {
        pending = "";
        status = "Connected";
      } else if (prior == null || !prior.connected) {
        connect(pendingDevice);
        return;
      }
    }
    if (pending.equals("on") && this.enabled) { status = "Bluetooth on"; pending = ""; }
    else if (pending.equals("off") && !this.enabled) { status = "Bluetooth off"; pending = ""; }
    else if (pending.equals("connect") && pendingDevice != null && pendingDevice.connected) { status = "Connected"; pending = ""; }
    else if (pending.equals("disconnect") && pendingDevice != null && !pendingDevice.connected) { status = "Disconnected"; pending = ""; }
    else if (pending.equals("forget") && (pendingDevice == null || !pendingDevice.bonded)) { status = "Forgotten"; pending = ""; }
    if ((page == DEVICE || page == FORGET) && (!this.enabled || device(activeId) == null)) {
      page = MAIN; activeId = null; status = "Device unavailable"; focus = null;
    } else if (page == FORGET && !device(activeId).bonded) {
      page = DEVICE; status = "Device no longer paired"; focus = null;
    } else if (page == POWER_OFF && !this.enabled) {
      page = MAIN; focus = "power";
    }
    if (pending.isEmpty() && pendingDevice != null) {
      if (pendingDevice.connected && status.equals("Disconnected")) status = "Connected";
      else if (!pendingDevice.connected && status.equals("Connected")) status = "Disconnected";
    }
    if (!status.equals(error) && pending.isEmpty()) error = "";
    rebuild(focus); redraw.run();
    connectPairedDevice();
    if (!this.enabled) discoveryStarted = false;
    else if (!discoveryStarted) {
      discoveryStarted = true;
      if (!this.scanning) radio.scan();
    }
  }

  public void pairingFailed(String id, String reason) {
    if (!pending.equals("pair") || !pendingId.equals(id)) return;
    pending = "";
    pendingId = null;
    if (pausedForPairing) close();
    else message(reason, "pair");
  }

  public void operationFailed(String action, String id, String reason) {
    if (action.equals("pair")) {
      pairingFailed(id, reason);
      return;
    }
    if (pending.equals("switch") && action.equals("disconnect") && id.equals(disconnecting)) {
      message(reason, "connect");
      return;
    }
    if (!action.equals(pending) || !id.equals(pendingId)) return;
    message(reason, action.equals("forget") ? "device:" + id : action);
  }

  public void message(String value) {
    message(value, focusedKey());
  }

  private void message(String value, String key) {
    if (!opened) return;
    Device target = device(pendingId);
    // A callback can arrive after the requested connection was confirmed. Only
    // suppress connection-specific errors for that same confirmed target.
    if (pending.isEmpty() && status.equals("Connected") && target != null && target.connected
        && ("Audio connection failed".equals(value)
            || "Audio connect request failed".equals(value)
            || "Bluetooth connect timed out".equals(value))) return;
    status = value == null ? "" : value;
    errorKey = key;
    error = status;
    if (pending.equals("connect")) error = "Turn it on and retry";
    if (pending.equals("switch")) {
      pending = "";
      error = status = "Disconnect and retry";
    }
    redraw.run();
  }

  public void wheel(int delta) {
    if (!opened || delta == 0 || items.isEmpty()) return;
    error = "";
    int choices = 0;
    for (int i = 0; i < items.size(); i++) if (!heading(i)) choices++;
    int step = delta > 0 ? 1 : -1;
    for (int n = Math.abs(delta % choices); n > 0; n--) {
      do { selected = (selected + step + items.size()) % items.size(); } while (heading(selected));
    }
    redraw.run();
  }

  public void center() {
    if (!opened || items.isEmpty()) return;
    error = "";
    String action = items.get(selected).key;
    if (page == MAIN) {
      if (action.equals("settings")) { systemSettings.run(); return; }
      if (action.equals("restart")) {
        pending = ""; status = ""; pendingId = null;
        ((RestartableRadio) radio).restart();
        return;
      }
      if (action.equals("power")) {
        if (!available) { status = "Bluetooth unavailable"; redraw.run(); return; }
        if (enabled) { status = ""; pending = ""; pendingId = null; page = POWER_OFF; rebuild(null); redraw.run(); }
        else { status = "Turning on…"; pending = "on"; redraw.run(); radio.power(true); }
      } else if (action.startsWith("device:") && enabled && device(action.substring(7)) != null) {
        status = ""; pending = ""; pendingId = null; activeId = action.substring(7);
        name = "";
        art = "headphones";
        cable = false;
        page = DEVICE; rebuild(null); redraw.run();
      }
    } else if (page == POWER_OFF) {
      if (action.equals("confirm") && available && enabled) { page = MAIN; rebuild("power"); status = "Turning off…"; pending = "off"; redraw.run(); radio.power(false); }
      else back();
    } else if (page == FORGET) {
      Device d = device(activeId);
      if (action.equals("confirm") && enabled && d != null && d.bonded) {
        fromProfile = false;
        page = MAIN; String id = activeId; activeId = null; rebuild("device:" + id); status = "Forgetting…"; pending = "forget"; pendingId = id; redraw.run(); radio.forget(id);
      } else back();
    } else {
      Device d = device(activeId);
      if (!enabled || d == null) { page = MAIN; activeId = null; status = "Device unavailable"; rebuild(null); redraw.run(); return; }
      if (action.equals("name") || action.equals("art") || action.equals("cable")) {
        if (action.equals("name")) name = next(SettingsMenu.NAMES, name);
        else if (action.equals("art")) art = next(PICTURES, art).toLowerCase(java.util.Locale.US);
        else cable = !cable;
        rebuild(action); redraw.run();
      } else if (action.equals("forget") && d.bonded) { status = ""; pending = ""; pendingId = null; page = FORGET; rebuild(null); redraw.run(); }
      else if (action.equals("pair") && !d.bonded && !d.connected) { presetsSaved = false; status = "Pairing…"; pending = "pair"; pendingId = d.id; redraw.run(); radio.pair(d.id); }
      else if (action.equals("connect") && d.bonded && !d.connected) connect(d);
      else if (action.equals("disconnect") && d.connected) { status = "Disconnecting…"; pending = "disconnect"; pendingId = d.id; redraw.run(); radio.disconnect(d.id); }
    }
  }

  public boolean back() {
    if (!opened || page == MAIN) return false;
    if (page == FORGET && fromProfile) {
      close();
      player.menu();
      redraw.run();
      return true;
    }
    error = status = ""; pending = ""; pendingId = null;
    if (page == FORGET) { page = DEVICE; rebuild("forget"); }
    else if (page == DEVICE) { String id = activeId; activeId = null; page = MAIN; rebuild("device:" + id); }
    else { page = MAIN; rebuild("power"); }
    redraw.run(); return true;
  }

  public boolean heading(int index) { return items.get(index).key.startsWith("heading:"); }
  public int selected() { return selected; }
  public int count() { return items.size(); }
  public String title() { Device d = device(activeId); return page == DEVICE && d != null ? deviceLabel(d) : page == FORGET && d != null ? "Forget " + deviceLabel(d) + "?" : page == POWER_OFF ? "Turn Bluetooth off?" : "Bluetooth"; }
  public String status() { return status; }
  public String label(int index) { return items.get(index).label; }
  String key(int index) { return items.get(index).key; }
  public String art(int index) {
    String key = key(index);
    return player != null && key.startsWith("device:") ? player.selector.art("bt:" + key.substring(7)) : "";
  }
  public String detail(int index) {
    Item item = items.get(index);
    if (item.key.equals(errorKey) && !error.isEmpty()) return error;
    if (item.key.equals("power") && (pending.equals("off") || pending.equals("on"))) return status;
    Device d = item.key.startsWith("device:") ? device(item.key.substring(7))
        : page == DEVICE && index == 0 ? device(activeId) : null;
    if (d == null) return item.detail;
    if (d.id.equals(pendingId) && !pending.isEmpty() && status.endsWith("…")) return status;
    String key = "bt:" + d.id;
    if (d.connected && player != null && key.equals(player.routes.selected()) && player.routes.ready(key))
      return player.recordingPlaying() ? "✓ Playing" : "✓ Connected";
    return d.connected ? "Connected" : d.bonded ? "Not connected" : "";
  }

  public static boolean shouldAutoConnect(boolean watching, boolean suppressed, boolean pending,
      boolean enabled, boolean busy, boolean rememberedAndBonded) {
    return watching && !suppressed && !pending && enabled && !busy && rememberedAndBonded;
  }

  private static String next(String[] values, String current) {
    for (int i = 0; i < values.length; i++)
      if (values[i].equalsIgnoreCase(current)) return values[(i + 1) % values.length];
    return values[0];
  }

  private void savePresets(Device d) {
    if (player != null) player.devicePresets(d.id, name, art, cable ? "Both" : "Bluetooth");
  }

  private String displayName(Device d) {
    String fallback = originalName(d);
    return !d.bonded || player == null ? fallback : player.outputPreference("output.name." + d.id, fallback);
  }

  private static String originalName(Device d) { return d.name == null || d.name.trim().isEmpty() ? d.id : d.name; }
  private String deviceLabel(Device d) {
    String name = displayName(d);
    List<String> matches = new ArrayList<String>();
    for (Device other : devices) if (displayName(other).equalsIgnoreCase(name)) matches.add(other.id);
    return OutputSelector.deviceLabel(name, d.id, matches);
  }
  private Device device(String id) { for (Device d : devices) if (d.id.equals(id)) return d; return null; }
  private String focusedKey() { return selected >= 0 && selected < items.size() ? items.get(selected).key : null; }
  private void add(String key, String label, String detail) { items.add(new Item(key, label, detail)); }
  private void rebuild(String focus) {
    items.clear();
    if (page == MAIN) {
      add("power", "Bluetooth", !available ? "Unavailable" : enabled ? "On" : "Off");
      if (enabled) {
        if (radio instanceof RestartableRadio) add("restart", "Restart Bluetooth", "");
        else add("settings", "System settings", "");
        add("heading:paired", "My Devices", "");
        for (Device d : devices) if (d.bonded)
          add("device:" + d.id, deviceLabel(d), d.connected ? "Connected" : "Not connected");
        add("heading:nearby", "Nearby Devices", scanning ? "Searching…" : "");
        for (Device d : devices) if (!d.bonded)
          add("device:" + d.id, deviceLabel(d), d.connected ? "Connected" : "");
      }
      if (!enabled || radio instanceof RestartableRadio) add("settings", "System settings", "");
    } else if (page == DEVICE) {
      Device d = device(activeId);
      if (d != null) {
        if (d.connected) add("disconnect", "Disconnect", "");
        else if (d.bonded) add("connect", "Connect", "");
        else add("pair", "Pair", "");
        if (d.bonded) add("forget", "Forget", "");
        else {
          add("name", "Name", name.isEmpty() ? originalName(d) : name);
          add("art", "Picture", Character.toUpperCase(art.charAt(0)) + art.substring(1));
          add("cable", "Also uses cable", cable ? "Yes" : "No");
        }
      }
    } else if (page == FORGET) { add("cancel", "Cancel", ""); add("confirm", "Forget device", ""); }
    else { add("cancel", "Cancel", ""); add("confirm", "Turn off", ""); }
    selected = 0;
    if (focus != null) for (int i = 0; i < items.size(); i++) if (items.get(i).key.equals(focus)) { selected = i; break; }
  }
}
