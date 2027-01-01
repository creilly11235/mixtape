package app.mixtape.y1;

import app.mixtape.y1.Controls.Press;

import java.nio.file.*;
import java.io.*;
import java.util.*;

/** Single-threaded host. All output callbacks are driven by the virtual clock. */
final class Engine {
  Player player;
  BluetoothMenu bluetooth;
  boolean wired = true, bt, charging;
  private MediaRoute route;
  private Mixer mixer = new Mixer();
  private String destination = "auto";
  MediaRoute.Output output;
  int battery = 100;
  long now;
  private final Path dir;
  private Path save;
  boolean tracks;
  private final Fixtures fixtures = new Fixtures();
  private final Library library;
  private int token, position, duration;
  private boolean clip, playing, radioOn, bonded, scanning;
  private int radioDelay, decoderCallbacks;
  private final TreeMap<Long,List<Runnable>> callbacks = new TreeMap<>();
  private long dwell = -1;
  private final Properties saved = new Properties();

  Engine(Path dir) throws IOException {
    this.dir = Files.createDirectories(dir);
    save = dir.resolve("direct.properties");
    library = fixtures.create(dir);
    restart();
  }

  private void restart() throws IOException {
    callbacks.clear();
    radioDelay = decoderCallbacks = 0;
    saved.clear();
    if (Files.exists(save)) try (InputStream in = Files.newInputStream(save)) { saved.load(in); }
    dwell = -1;
    playing = scanning = false;
    priorBt = bt;
    // A fresh demo profile represents a listener who has already selected AUX.
    saved.putIfAbsent("output", "aux");
    player = new Player(library, new Output(), saved, 1, tracks);
    route = new MediaRoute();
    player.routes.bind(new Radio());
    routes();
    player.batteryStatus(battery, charging);
    bluetooth = new BluetoothMenu(new Radio(), () -> {}, () -> bluetooth.message("Unavailable in simulation"), player);
  }

  private class Output implements Player.Output, Player.VolumeEditor {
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
    public void volume(int percent) {} // Preference restore never changes a system step.
    public boolean editVolume(int percent) { return mixer.edit(player, percent); }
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

  private boolean priorBt;

  // The plug, the A2DP connection and the active music route can change separately.
  private void routes() { routes(false); }

  private void routes(boolean explicitPlay) {
    if (priorBt != bt) route.noteBluetooth(bt);
    priorBt = bt;
    int mask = switch (destination) {
      case "wired" -> 4;
      case "bt" -> 0x80;
      case "speaker" -> 2;
      case "mixed" -> 6;
      default -> bt ? 0x80 : wired ? 4 : 2;
    };
    if (explicitPlay) route.clearNoisyBluetooth(now, bt, bt, mask);
    route.reconcileWired(now, wired, wired, mask);
    output = route.observe(wired, bt, mask);
    String key = output == MediaRoute.Output.WIRED ? "aux"
        : output == MediaRoute.Output.BLUETOOTH ? "bt:test" : mask == 2 ? "speaker" : "";
    player.jack = wired ? "Plugged" : "Unplugged";
    player.bluetoothAudio = bt ? "Connected" : radioOn ? "Disconnected" : "Off";
    player.routes.availability(wired, !radioOn ? null : List.of(new BluetoothMenu.Device(
        "test", "Studio headphones", bonded, bt)), now);
    if (!player.routes.managed()) player.routes.startup(key, now);
    else player.routes.observe(key, now);
    mixer.refresh(player);
    if (player.routes.visible()) dwell = -1;
  }

  private void updateRadio() {
    bluetooth.update(true, radioOn, scanning,
        List.of(new BluetoothMenu.Device("test", "Studio headphones", bonded, bt)));
    routes();
  }

  private class Radio implements BluetoothMenu.RestartableRadio, Routes.Radio {
    private int generation;
    public void cancelRequest() { generation++; }
    public void request(String key, boolean automatic) {
      if (automatic && !radioOn) return;
      int serial = ++generation;
      after(Math.max(1, radioDelay), () -> {
        if (serial != generation) return;
        if ("bt:test".equals(key) && bonded) radioOn = bt = true;
        else if (!automatic && !key.startsWith("bt:")) bt = false;
        updateRadio();
      });
    }
    public void start(BluetoothMenu menu) { updateRadio(); }
    public void close() { scanning = false; }
    public void restart() { power(false); power(true); }
    public void power(boolean on) { radioOn = on; if (!on) bt = scanning = false; updateRadio(); if (on) player.routes.bluetoothOn(); }
    public void scan() { scanning = true; updateRadio(); }
    public void stopScan() { scanning = false; updateRadio(); }
    public boolean audioReady() { return radioOn; }
    public void pair(String id) { bonded = true; updateRadio(); }
    public void connect(String id) {
      after(radioDelay, () -> {
        if (!radioOn || !bonded) return;
        bt = true;
        updateRadio();
      });
    }
    public void disconnect(String id) {
      after(radioDelay, () -> { bt = false; updateRadio(); });
    }
    public void forget(String id) { bonded = bt = false; updateRadio(); }
  }

  private void finish(boolean success) {
    if (!playing) return;
    playing = false;
    player.complete(token, success);
  }

  private void after(int delay, Runnable callback) {
    if (delay == 0) callback.run();
    else callbacks.computeIfAbsent(now + delay, k -> new ArrayList<>()).add(callback);
  }

  void advance(long until) {
    // Report progress at every checkpoint, even when a tick spans several recordings.
    while (now < until) {
      long next = dwell < 0 ? until : Math.min(until, dwell);
      next = Math.min(next, route.nextWiredCheck(now));
      next = Math.min(next, player.routes.nextDeadline());
      if (!callbacks.isEmpty()) next = Math.min(next, callbacks.firstKey());
      if (playing) {
        next = Math.min(next, now + duration - position);
        if (!clip) next = Math.min(next, now + player.millisUntilCheckpoint());
        position += (int)(next - now);
        if (!clip) player.progress(position, duration);
      }
      now = next;
      List<Runnable> due = callbacks.remove(now);
      if (due != null) due.forEach(Runnable::run);
      if (route.needsWiredCheck(now)) routes();
      player.routes.tick(now);
      if (playing && position >= duration) finish(true);
      if (now == dwell) { dwell = -1; player.dwell(); }
    }
  }

  void command(String line) throws IOException {
    String[] a = line.split(" ");
    Focus before = new Focus(player);
    boolean on = line.endsWith(" on");
    switch (a[0]) {
      case "fixture" -> fixtures.setPresent(a[2], a[1].equals("restore"));
      case "after" -> {
        if (!playing) throw new IllegalArgumentException("No active decoder");
        int captured = token;
        after(Integer.parseInt(a[1]), () -> {
          decoderCallbacks++;
          if (token == captured) playing = false;
          player.complete(captured, a[2].equals("end"));
        });
      }
      case "radio" -> radioDelay = Integer.parseInt(a[1]);
      case "hold" -> player.holdMenu();
      case "holdplay" -> player.holdPlay();
      case "route" -> { destination = a[1]; routes(); }
      case "wake" -> { routes(); player.routes.wake(player.routes.detected(), now); }
      case "noisy" -> { route.noteNoisyAt(now); routes(); }
      case "wired" -> { wired = on; route.noteWired(on); routes(); }
      case "jack" -> { wired = on; routes(); } // Live state without a broadcast.
      case "bt" -> { bt = on; if (bt) radioOn = bonded = true; updateRadio(); }
      case "mixer" -> {
        mixer.inject(a[1], a[2]);
        mixer.refresh(player);
      }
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
        fixtures.restoreAll();
        Files.deleteIfExists(dir.resolve("tracks.properties"));
        Files.deleteIfExists(dir.resolve("direct.properties"));
        tracks = false;
        save = dir.resolve("direct.properties");
        destination = "auto";
        mixer = new Mixer();
        wired = true;
        bt = charging = radioOn = bonded = false;
        battery = 100;
        now = 0;
        restart();
        return;
      }
      default -> throw new IllegalArgumentException("Unknown event");
    }
    afterChange(before);
  }

  void press(Press button, Press action, int steps, Updates updates) {
    Focus before = new Focus(player);
    String choice = player.selector.choice();
    if (button == Press.PLAY || (button == Press.CENTER && (!choice.isEmpty() || before.screen == Player.PLAYBACK))) {
      if (button == Press.CENTER && player.routes.reconnecting()) player.routes.back();
      routes(true);
      if (!choice.isEmpty() && !choice.equals(player.selector.choice())) return;
    }
    if (player.selector.visible()) {
      if (action.wheel()) player.wheel(steps);
      else if (action == Press.CENTER) player.center();
      else if (action == Press.PLAY) player.playPause();
      else if (action == Press.MENU) player.menu();
      afterChange(before);
      return;
    }
    if (action.wheel()) {
      if (before.screen == Player.BLUETOOTH) bluetooth.wheel(steps);
      else if (updates != null) updates.wheel(steps);
      else player.wheel(steps);
    } else if (action == Press.CENTER) {
      if (before.screen == Player.BLUETOOTH) bluetooth.center();
      else if (updates != null) updates.select(player, Profile.NAME);
      else player.center();
    } else if (action == Press.MENU) {
      if (updates != null) updates.menu();
      else if (before.screen != Player.BLUETOOTH || !bluetooth.back()) player.menu();
    } else if (action == Press.PLAY) player.playPause();
    else player.skip(action.direction);
    afterChange(before);
  }

  private record Focus(int screen, int home, int selected, int detail) {
    Focus(Player player) {
      this(player.screen, player.home, player.selected, player.detailSelected);
    }
  }

  private void afterChange(Focus before) {
    boolean radio = before.screen == Player.BLUETOOTH;
    if (!radio && player.screen == Player.BLUETOOTH) bluetooth.open();
    if (radio && player.screen != Player.BLUETOOTH) bluetooth.close();
    if (!before.equals(new Focus(player)))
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
    s.put("outputChoice", p.selector.choice());
    s.put("shelf", p.shelf.stream().map(c -> c.title).toList());
    s.put("selected", p.selected);
    s.put("setting", p.setting);
    if (p.screen == Player.SETTINGS) {
      s.put("settingsPage", p.settings.title());
      s.put("settingValue", p.settings.value(p.setting));
    }
    s.put("settingLabel", p.screen == Player.SETTINGS ? p.settings.label(p.setting) : null);
    s.put("trackSelection", p.trackSelection);
    s.put("active", p.active == null ? null : p.active.title);
    s.put("track", p.track);
    s.put("title", p.active == null ? null : p.active.tracks.get(p.track).title);
    s.put("tracks", p.active == null ? 0 : p.active.tracks.size());
    s.put("positionMs", p.positionMs);
    s.put("durationMs", p.durationMs);
    s.put("audio", !playing ? "silent" : clip ? "clip" : "media");
    s.put("decoderCallbacks", decoderCallbacks);
    s.put("paused", p.paused);
    s.put("speaking", p.speaking);
    s.put("diagnostics", p.diagnostics);
    s.put("systemLevel", p.diagnostics ? p.systemLevel() : null);
    s.put("mixer", mixer.snapshot());
    s.put("listeningVolume", p.listeningVolume());
    s.put("muteReason", p.outputReady() ? p.muteReason() : null);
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
    s.put("selectedOutput", p.routes.selected());
    s.put("detectedOutput", p.routes.detected());
    s.put("reconnecting", p.routes.reconnecting());
    s.put("pendingOutput", p.routes.pending());
    s.put("wired", wired);
    s.put("bt", bt);
    s.put("battery", battery);
    s.put("charging", charging);
    s.put("bluetoothLabel", bluetooth.label(bluetooth.selected()));
    s.put("bluetoothDetail", bluetooth.detail(bluetooth.selected()));
    s.put("bluetoothStatus", bluetooth.status());
    s.put("bluetoothSelected", bluetooth.selected());
    s.put("saved", new TreeMap<>(saved));
    return s;
  }
}
