package app.mixtape.y1;

import java.util.*;

/** Transient listening choices layered over the current browse or playback screen. */
public final class OutputSelector {
  private final Player player;
  private final Routes routes;
  private final Map<String, BluetoothMenu.Device> devices = new TreeMap<String, BluetoothMenu.Device>();
  private String focus = "aux";
  private boolean transport, wired;
  private String newcomer;
  private long expires;

  OutputSelector(Player player) {
    this.player = player;
    routes = player.routes;
  }

  public boolean visible() { return routes.visible() || newcomer != null; }
  public String choice() { return visible() ? focus : ""; }

  public void devices(List<BluetoothMenu.Device> snapshot) {
    devices.clear();
    for (BluetoothMenu.Device d : snapshot) if (d.bonded) devices.put(d.id, d);
    player.settings.refreshDevices();
    if (newcomer != null) {
      BluetoothMenu.Device offered = devices.get(id(newcomer));
      if (offered == null || !offered.connected) close();
    }
    if (routes.visible() && focus.contains(":") && !devices.containsKey(id(focus))) {
      routes.back();
      transport = false;
      focus = "aux";
    }
    if (routes.visible() && !single() && !transport && !items().contains(focus)) focus = "aux";
  }

  private static String id(String key) { return key.substring(key.indexOf(':') + 1); }

  public List<String> saved() {
    List<String> keys = new ArrayList<String>();
    for (String id : devices.keySet()) keys.add("bt:" + id);
    return keys;
  }

  public String connection(String key) {
    String mode = player.outputPreference("output.connection." + id(key), "");
    if (mode.equals("AUX") || mode.equals("Both") || mode.equals("Bluetooth")) return mode;
    // Older profiles only recorded whether a paired device also accepted a cable.
    return Boolean.parseBoolean(player.outputPreference("output.cable." + id(key), "false"))
        ? "Both" : "Bluetooth";
  }

  public String name(String key) {
    return player.outputPreference("output.name." + id(key), "");
  }

  public void configure(String key, String name, String art, String connection) {
    if (!devices.containsKey(id(key))) return;
    player.devicePresets(id(key), name, art, connection);
  }

  // Profile changes affect future choices only, never the current playing route.
  boolean allowed(String key) {
    if (key.startsWith("bt:")) return !connection(key).equals("AUX");
    if (key.startsWith("aux:")) {
      // A legacy last-used cable can predate profile storage.
      return !player.outputPreference("output.connection." + id(key), "").equals("Bluetooth");
    }
    return true;
  }

  private String itemKey(String key) {
    return connection(key).equals("AUX") ? "aux:" + id(key) : "bt:" + id(key);
  }

  public String label(String key) {
    if (key.equals("aux")) return "AUX cable";
    if (key.equals("speaker")) return "Y1 speaker";
    if (key.equals("skip")) return "Skip for now";
    String deviceId = id(key);
    String label = displayName(deviceId);
    List<String> matches = new ArrayList<String>();
    for (String other : devices.keySet())
      if (displayName(other).equalsIgnoreCase(label)) matches.add(other);
    return deviceLabel(label, deviceId, matches);
  }

  // Keep the distinguishing part visible even when the device name is truncated.
  static String deviceLabel(String name, String id, List<String> matches) {
    if (matches.size() < 2) return name;
    String tag = id.substring(Math.max(0, id.length() - 5));
    for (String other : matches) {
      if (!other.equals(id) && other.endsWith(tag)) {
        Collections.sort(matches);
        tag = (matches.indexOf(id) + 1) + " · " + tag;
        break;
      }
    }
    return tag + " · " + name;
  }

  private String displayName(String deviceId) {
    BluetoothMenu.Device d = devices.get(deviceId);
    String fallback = d == null || d.name == null || d.name.isEmpty() ? "Headphones" : d.name;
    return player.outputPreference("output.name." + deviceId, fallback);
  }

  public String art(String key) {
    if (key.equals("speaker")) return "player";
    if (!key.contains(":")) return key;
    String art = player.outputPreference("output.art." + id(key), "headphones");
    return art.equals("earbuds") || art.equals("car") || art.equals("speaker") ? art : "headphones";
  }

  // The connection changes the picture, never the saved preset or spoken title.
  String routeArt(String key) {
    return picture(art(key), key.startsWith("aux:"));
  }

  String profileArt(String key, String preset) {
    return picture(preset, key.startsWith("bt:") && connection(key).equals("AUX"));
  }

  private static String picture(String preset, boolean wired) {
    return wired && preset.equals("headphones") ? "headphones-wired" : preset;
  }

  public void announceChoice(String key) {
    player.announceChoice("voice/output-" + art(key) + ".mp3");
  }

  List<String> items() {
    if (newcomer != null) return Arrays.asList(routes.selected(), newcomer);
    if (transport) return Arrays.asList("bt:" + id(focus), "aux:" + id(focus));
    List<String> choices = new ArrayList<String>();
    choices.add("aux");
    for (String key : saved()) choices.add(itemKey(key));
    if (player.speakerEnabled) choices.add("speaker");
    choices.add("skip");
    return choices;
  }

  private String preferred() {
    return routes.selected().isEmpty() ? routes.last() : routes.selected();
  }

  boolean confirmingCable() { return wired; }

  boolean single() { return wired || !routes.pending().isEmpty() || !routes.failed().isEmpty(); }

  String heading() {
    if (newcomer != null) return "Switch audio?";
    if (routes.reconnecting()) return "Reconnecting…";
    if (!routes.failed().isEmpty()) return "Couldn’t connect";
    if (!routes.pending().isEmpty()) return "Connecting…";
    if (wired) return "Use this cable?";
    if (transport) return "How to connect?";
    return "Audio Output";
  }

  public String status() {
    if (focus.equals("skip")) return "Browse without sound";
    if (single() && !wired) {
      String detected = routes.detected();
      boolean bluetooth = detected.startsWith("bt:") && detected.length() > 3;
      if (focus.startsWith("aux")) {
        if (!routes.cablePlugged()) return "Plug in the cable";
        if (routes.ready(focus)) return "Cable · Ready";
        if (!routes.pending().isEmpty()) return "Switching to cable";
        return bluetooth ? "Disconnect Bluetooth" : "Cable unavailable";
      }
      if (detected.equals("aux")) return "Unplug the cable";
      if (focus.equals("speaker")) return bluetooth ? "Disconnect Bluetooth" : "Speaker unavailable";
      return "Turn it on and bring it closer";
    }
    boolean dual = !transport && focus.startsWith("bt:") && connection(focus).equals("Both");
    String selected = routes.selected();
    String mode = focus.startsWith("bt:") ? "Bluetooth" : focus.startsWith("aux") ? "Cable" : "Built-in";
    if (dual && selected.equals("aux:" + id(focus))) return "Cable · Selected";
    if (selected.equals(focus)) return mode + " · Selected";
    if (dual) mode = "Bluetooth or cable";
    BluetoothMenu.Device d = devices.get(id(focus));
    if (routes.ready(focus) || dual && routes.ready("aux")) return mode + " · Ready";
    if (focus.startsWith("bt:") && d != null && d.connected) return mode + " · Connected";
    // The jack can confirm a cable, but cannot identify a saved device.
    if ((focus.startsWith("aux") || dual) && routes.cablePlugged())
      return focus.equals("aux") ? "Cable · Connected" : "Cable plugged in";
    return mode + (focus.equals("speaker") ? " · Unavailable" : " · Not connected");
  }

  String hint() {
    if (!routes.failed().isEmpty()) return "Center to retry   ·   Menu to go back";
    if (!routes.pending().isEmpty()) return "Menu to go back";
    return "Center to choose   ·   Menu to go back";
  }

  void open() {
    close();
    focus = preferred();
    if (focus.contains(":")) focus = itemKey(focus);
    if (!items().contains(focus)) focus = "aux";
  }

  void dismissArrival() { newcomer = null; }

  void close() {
    transport = wired = false;
    newcomer = null;
  }

  public void arrival(String key) {
    if (!allowed(key) || routes.visible() || !player.recordingPlaying() || key.equals(routes.selected())) return;
    if (key.startsWith("aux")) {
      routes.manual();
      focus = key;
      wired = true;
    } else if (newcomer == null && key.startsWith("bt:")) {
      newcomer = key;
      focus = routes.selected();
      expires = routes.now() + 8000;
    }
  }

  public int seconds() {
    return newcomer == null ? 0 : (int) ((expires - routes.now() + 999) / 1000);
  }

  void tick(long now) {
    if (newcomer != null && (now >= expires || !player.recordingPlaying()
        || !routes.ready(routes.selected()))) close();
  }

  void wheel(int delta) {
    if (delta == 0) return;
    wired = false;
    if (routes.reconnecting() || !routes.pending().isEmpty() || !routes.failed().isEmpty())
      routes.back();
    List<String> items = items();
    int size = items.size();
    focus = items.get((items.indexOf(focus) + delta % size + size) % size);
  }

  void center() {
    if (newcomer != null) {
      if (newcomer.equals(focus)) {
        String key = newcomer;
        routes.manual();
        focus = key;
        routes.choose(key);
      } else close();
      return;
    }
    wired = false;
    if (!routes.pending().isEmpty()) return;
    if (!routes.failed().isEmpty()) routes.retry();
    else if ("skip".equals(focus)) routes.skip();
    else if (!transport && focus.startsWith("bt:") && connection(focus).equals("Both")) {
      routes.back();
      transport = true;
      if (preferred().equals("aux:" + id(focus))) focus = preferred();
    } else routes.choose(focus);
  }

  void menu() {
    if (newcomer != null) { close(); return; }
    if (!routes.pending().isEmpty() || !routes.failed().isEmpty()) routes.back();
    else if (transport) {
      transport = false;
      focus = "bt:" + id(focus);
    } else routes.cancel();
  }
}
