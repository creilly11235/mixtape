package app.mixtape.y1;

import java.nio.file.*;
import java.io.*;
import java.util.*;

/** Single-threaded host. All output callbacks are driven by the virtual clock. */
final class Engine {
  Player player;
  BluetoothMenu bluetooth;
  boolean wired = true, bt, charging;
  private MediaRoute route;
  private String destination = "auto";
  MediaRoute.Output output;
  int battery = 100;
  long now;
  private final Path dir;
  private Path save;
  boolean tracks;
  private final Library library;
  private int token, position, duration;
  private boolean clip, playing, radioOn, bonded, scanning;
  private long dwell = -1;
  private final Properties saved = new Properties();

  Engine(Path dir) throws IOException {
    this.dir = Files.createDirectories(dir);
    save = dir.resolve("direct.properties");
    library = Fixtures.create(dir);
    restart();
  }

  private void restart() throws IOException {
    saved.clear();
    if (Files.exists(save)) try (InputStream in = Files.newInputStream(save)) { saved.load(in); }
    dwell = -1;
    playing = scanning = false;
    priorWired = wired;
    priorBt = bt;
    player = new Player(library, new Output(), saved, 1, tracks);
    route = new MediaRoute();
    routes();
    player.batteryStatus(battery, charging);
    bluetooth = new BluetoothMenu(new Radio(), () -> {}, () -> bluetooth.message("Unavailable in simulation"));
  }

  private class Output implements Player.Output {
    public void play(String path, boolean isClip, int pos, int t) {
      clip = isClip;
      position = pos;
      duration = !clip ? 30000 : path.startsWith("voice/battery") ? 2000 : 1000;
      token = t;
      playing = true;
      player.started(t);
      if (!clip) player.progress(pos, duration);
    }
    public void stop() { playing = false; }
    public void pause() { playing = false; }
    public void resume() { playing = true; }
    public void volume(int percent) {}
    public boolean exists(String path) { return Files.isRegularFile(dir.resolve(path)); }
    public void save(Properties p) {
      try {
        Path tmp = dir.resolve("state.tmp");
        try (OutputStream out = Files.newOutputStream(tmp)) { p.store(out, "Twin state"); }
        Files.move(tmp, save, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        saved.clear();
        saved.putAll(p);
      } catch (IOException e) { throw new UncheckedIOException(e); }
    }
  }

  private boolean priorWired = true, priorBt;

  private void lost() {
    dwell = -1;
    player.setHeadphonesConnected(false);
    player.pauseForSafety();
  }

  // The plug, the A2DP connection and the active music route can change separately.
  private void routes() { routes(false); }

  private void routes(boolean explicitPlay) {
    if (priorBt != bt) route.noteBluetooth(bt);
    if ((priorWired && !wired) || (priorBt && !bt)) lost();
    priorWired = wired;
    priorBt = bt;
    int mask = switch (destination) {
      case "wired" -> 4;
      case "bt" -> 0x80;
      case "speaker" -> 2;
      case "mixed" -> 6;
      default -> bt ? 0x80 : wired ? 4 : 0;
    };
    if (explicitPlay) route.clearNoisyBluetooth(now, bt, bt, mask);
    route.reconcileWired(now, wired, wired, mask);
    output = route.observe(wired, bt, mask);
    player.setHeadphonesConnected(output != MediaRoute.Output.NONE);
  }

  private void updateRadio() {
    bluetooth.update(true, radioOn, scanning,
        List.of(new BluetoothMenu.Device("test", "Studio headphones", bonded, bt)));
    routes();
  }

  private class Radio implements BluetoothMenu.Radio {
    public void start(BluetoothMenu menu) { updateRadio(); }
    public void close() { scanning = false; }
    public void power(boolean on) { radioOn = on; if (!on) bt = scanning = false; updateRadio(); }
    public void scan() { scanning = true; updateRadio(); }
    public void stopScan() { scanning = false; updateRadio(); }
    public boolean audioReady() { return radioOn; }
    public void pair(String id) { bonded = true; updateRadio(); }
    public void connect(String id) { bt = true; updateRadio(); }
    public void disconnect(String id) { bt = false; updateRadio(); }
    public void forget(String id) { bonded = bt = false; updateRadio(); }
  }

  private void finish(boolean success) {
    if (!playing) return;
    playing = false;
    player.complete(token, success);
  }

  void advance(long until) {
    // Split at each callback so one large tick equals many smaller ticks.
    while (now < until) {
      long next = dwell < 0 ? until : Math.min(until, dwell);
      if (playing) {
        next = Math.min(next, now + duration - position);
        position += (int)(next - now);
        if (!clip) player.progress(position, duration);
      }
      now = next;
      if (route.needsWiredCheck(now)) routes();
      if (playing && position >= duration) finish(true);
      if (now == dwell) { dwell = -1; player.dwell(); }
    }
  }

  void command(String line) throws IOException {
    String[] a = line.split(" ");
    int before = player.screen, home = player.home, selected = player.selected, detail = player.detailSelected;
    boolean radio = before == Player.BLUETOOTH;
    boolean on = line.endsWith(" on");
    switch (a[0]) {
      case "wheel" -> {
        int steps = Integer.parseInt(a[1]);
        if (radio) bluetooth.wheel(steps);
        else if (before != Player.PLAYBACK) player.wheel(steps);
      }
      case "next", "prev" -> {
        int direction = line.equals("next") ? 1 : -1;
        if (radio) bluetooth.wheel(direction); else player.skip(direction);
      }
      case "play", "center" -> {
        if (line.equals("play") || before == Player.PLAYBACK) routes(true);
        if (radio) bluetooth.center();
        else if (line.equals("center")) player.center();
        else player.playPause();
      }
      case "menu" -> { if (!radio || !bluetooth.back()) player.menu(); }
      case "hold" -> player.holdMenu();
      case "route" -> { destination = a[1]; routes(); }
      case "noisy" -> { route.noteNoisyAt(now); lost(); routes(); }
      case "wired" -> { wired = on; route.noteWired(on); routes(); }
      case "bt" -> { bt = on; if (bt) radioOn = bonded = true; updateRadio(); }
      case "battery" -> { battery = Integer.parseInt(a[1]); player.batteryStatus(battery, charging); }
      case "charging" -> { charging = on; player.batteryStatus(battery, charging); }
      case "end", "error" -> finish(line.equals("end"));
      case "profile" -> {
        player.checkpoint();
        tracks = a[1].equals("tracks");
        save = dir.resolve(a[1] + ".properties");
        restart();
        return;
      }
      case "restart" -> { player.checkpoint(); restart(); return; }
      case "reset" -> {
        Files.deleteIfExists(dir.resolve("tracks.properties"));
        Files.deleteIfExists(dir.resolve("direct.properties"));
        tracks = false;
        save = dir.resolve("direct.properties");
        destination = "auto";
        wired = true;
        bt = charging = radioOn = bonded = false;
        battery = 100;
        now = 0;
        restart();
        return;
      }
      default -> throw new IllegalArgumentException("Unknown event");
    }
    if (!radio && player.screen == Player.BLUETOOTH) bluetooth.open();
    if (radio && player.screen != Player.BLUETOOTH) bluetooth.close();
    if (before != player.screen || home != player.home || selected != player.selected || detail != player.detailSelected)
      dwell = player.screen == Player.HOME || player.screen == Player.SHELF || player.screen == Player.DETAIL ? now + 500 : -1;
  }

  Map<String,Object> state() {
    Player p = player;
    Map<String,Object> s = new LinkedHashMap<>();
    s.put("now", now);
    s.put("profile", tracks ? "tracks" : "direct");
    s.put("detailSelected", p.detailSelected);
    s.put("screen", List.of("home","shelf","playback","settings","detail","bluetooth").get(p.screen));
    s.put("home", p.home);
    s.put("shelf", p.shelf.stream().map(c -> c.title).toList());
    s.put("selected", p.selected);
    s.put("setting", p.setting);
    s.put("trackSelection", p.trackSelection);
    s.put("active", p.active == null ? null : p.active.title);
    s.put("track", p.track);
    s.put("title", p.active == null ? null : p.active.tracks.get(p.track).title);
    s.put("tracks", p.active == null ? 0 : p.active.tracks.size());
    s.put("positionMs", p.positionMs);
    s.put("durationMs", p.durationMs);
    s.put("audio", !playing ? "silent" : clip ? "clip" : "media");
    s.put("paused", p.paused);
    s.put("speaking", p.speaking);
    s.put("volume", p.volume);
    s.put("maxVolume", p.maxVolume);
    s.put("adjusting", p.adjusting);
    s.put("spoken", p.spoken);
    s.put("speakerEnabled", p.speakerEnabled);
    s.put("headphonesRequired", p.headphonesRequired);
    s.put("updateAvailable", p.updateAvailable);
    s.put("warning", p.batteryWarningVisible ? p.batteryWarningLevel : 0);
    s.put("error", p.error);
    s.put("output", output.name().toLowerCase(Locale.ROOT));
    s.put("wired", wired);
    s.put("bt", bt);
    s.put("battery", battery);
    s.put("charging", charging);
    s.put("bluetoothStatus", bluetooth.status());
    s.put("bluetoothSelected", bluetooth.selected());
    s.put("saved", new TreeMap<>(saved));
    return s;
  }
}
