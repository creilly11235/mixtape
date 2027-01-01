package app.mixtape.y1;

import java.util.*;

/**
 * Pure player policy. Host calls progress while media is active and checkpoint on pause, lifecycle
 * stop and periodic intervals. Output.save must be atomic. Tokens invalidate obsolete callbacks;
 * clip failures release the media gate. Shelf speech is suppressed while media is active to
 * preserve background audio.
 */
public final class Player {
  public final Routes routes = new Routes(this);
  public final OutputSelector selector = new OutputSelector(this);

  public boolean outputReady() {
    return routes.managed() ? !routes.visible() && routes.ready(routes.selected())
        : headphonesConnected || speakerEnabled;
  }

  public boolean recordingPlaying() { return mediaActive && startRecorded && !paused; }

  public void cancelAutomaticResume() { routes.interrupt(); }

  private boolean waitingForPlay;

  void requirePlay() {
    waitingForPlay = true;
    previousPress = -1;
  }

  void resumeRecording() {
    if (paused && mediaActive && outputReady()) {
      waitingForPlay = false;
      paused = false;
      out.resume();
    }
  }

  public String outputPreference(String preference, String fallback) {
    return state.getProperty(preference, fallback);
  }

  // A disabled or inaccessible adapter supplies no inventory. Keep remembered
  // devices selectable, without claiming any live Bluetooth connections.
  List<BluetoothMenu.Device> pairedDevices(List<BluetoothMenu.Device> snapshot) {
    final String prefix = "output.device.";
    Set<String> previous = new HashSet<String>();
    for (String key : state.stringPropertyNames())
      if (key.startsWith(prefix)) previous.add(key.substring(prefix.length()));
    if (snapshot == null) {
      List<BluetoothMenu.Device> remembered = new ArrayList<BluetoothMenu.Device>();
      for (String id : previous)
        remembered.add(new BluetoothMenu.Device(id, state.getProperty(prefix + id), true, false));
      return remembered;
    }
    boolean changed = false;
    for (BluetoothMenu.Device d : snapshot) if (d.bonded) {
      previous.remove(d.id);
      String name = d.name == null ? "" : d.name;
      if (!name.equals(state.getProperty(prefix + d.id))) {
        state.setProperty(prefix + d.id, name);
        changed = true;
      }
    }
    for (String id : previous) {
      routes.forgot(id);
      state.remove(prefix + id);
      state.remove("output.art." + id);
      state.remove("output.name." + id);
      state.remove("output.cable." + id);
      state.remove("output.connection." + id);
      forgetLevel("bt:" + id);
      state.remove(limitKey("bt:" + id));
      forgetLevel("aux:" + id);
      changed = true;
    }
    if (changed) save();
    return snapshot;
  }

  void devicePresets(String id, String name, String art, String connection) {
    if (name.isEmpty()) state.remove("output.name." + id);
    else state.setProperty("output.name." + id, name);
    state.setProperty("output.art." + id, art);
    state.remove("output.cable." + id);
    state.setProperty("output.connection." + id, connection);
    save();
  }

  private boolean announceHome;
  public void announceChoice(String clip) {
    announce(clip, false);
    if (screen == HOME) {
      if (speaking) announceHome = true;
      else dwell();
    }
  }

  public interface VolumeEditor {
    /** Reject the edit if the mixer has already switched to a different output. */
    boolean editVolume(int percent);
  }

  public interface Output {
    void play(String path, boolean clip, int positionMs, int token);

    void stop();

    void pause();

    void resume();

    void volume(int percent);

    boolean exists(String path);

    void save(Properties state);
  }

  public static final int HOME = 0, SHELF = 1, PLAYBACK = 2, SETTINGS = 3, DETAIL = 4, BLUETOOTH = 5;
  public int screen = HOME,
      home = 0,
      selected = 0,
      track = 0,
      positionMs = 0,
      durationMs = 0,
      volume = 70,
      maxVolume = 75,
      setting = 0;
  // Raising a limit must not boost decoder gain until the user adjusts volume.
  int gainCeiling;
  public List<Library.Cover> shelf = new ArrayList<Library.Cover>();
  public Library.Cover active, detailCover;
  public int detailSelected;
  public final boolean albumDetails;

  public final SettingsMenu settings = new SettingsMenu(this);

  public enum Choice {
    DEVICES("My devices"), PARENTS("Parental controls"), SYSTEM("System"),
    OUTPUT("Audio output"), SAVED("Saved devices"), SOUND("Sound check"),
    LIMITS("Volume limits"), DEVICE("Device"), EMPTY("No saved devices"),
    NAME("Name"), ART("Illustration"), CONNECTION("Connection"), FORGET("Forget device"),
    OPTION("Option"), RESET("Use default"), ANDROID("Android settings"),
    VOLUME("Volume") {
      public int level(Player p) { return p.listeningVolume(); }
      void select(Player p) { p.toggleAdjustment(); }
      void adjust(Player p, int delta) {
        int next = Math.max(0, Math.min(p.maxVolume, level(p) + delta));
        if (p.out instanceof VolumeEditor) {
          if (!((VolumeEditor) p.out).editVolume(next)) return;
        } else p.out.volume(next);
        p.volume = next;
        p.gainCeiling = p.maxVolume;
        p.rememberLevel();
      }
    },
    LIMIT("Volume limit") {
      public int level(Player p) { return p.settings.level(); }
      void select(Player p) { p.toggleAdjustment(); }
      void adjust(Player p, int delta) {
        p.settings.adjustLimit(delta);
      }
    },
    BLUETOOTH("Bluetooth") {
      public String value(Player p) { return "›"; }
      void select(Player p) {
        p.pauseForSafety();
        p.screen = Player.BLUETOOTH;
      }
    },
    SPEAKER("Built-in speaker") {
      public String value(Player p) { return p.speakerEnabled ? "On" : "Off"; }
      void select(Player p) {
        p.speakerEnabled = !p.speakerEnabled;
        if (!p.speakerEnabled && !p.headphonesConnected) {
          p.pauseForSafety();
          p.headphonesRequired = p.active != null;
        }
        if (p.speakerEnabled) p.headphonesRequired = false;
        if (p.routes.managed()) p.routes.observe(p.routes.detected(), p.routes.now());
        p.save();
      }
    },
    SPOKEN("Spoken titles") {
      public String value(Player p) { return p.spoken ? "On" : "Off"; }
      void select(Player p) { p.spoken = !p.spoken; p.save(); }
    },
    TRACK_SELECTION("Track selection") {
      public String value(Player p) { return p.trackSelection ? "On" : "Off"; }
      void select(Player p) { p.trackSelection = !p.trackSelection; p.save(); }
    },
    UPDATE("Update player") {
      boolean visible(Player p) { return p.updateAvailable; }
      void select(Player p) { p.updateRequested = p.updateAvailable; }
    },
    DONE("Done") {
      void select(Player p) { p.screen = HOME; }
    };

    public final String label;
    Choice(String label) { this.label = label; }
    boolean visible(Player p) { return true; }
    public int level(Player p) { return -1; }
    public String value(Player p) {
      int percent = level(p);
      return percent < 0 ? "" : percent + "%";
    }
    void select(Player p) { p.settings.select(this); }
    void adjust(Player p, int delta) { throw new IllegalStateException("Not adjustable"); }
  }

  List<Choice> systemChoices() {
    List<Choice> rows = new ArrayList<Choice>();
    rows.add(Choice.ANDROID);
    if (Choice.UPDATE.visible(this)) rows.add(Choice.UPDATE);
    rows.add(Choice.DONE);
    return rows;
  }
  public boolean trackSelection;
  private boolean activeFromDetail, provisionalTrack;
  public boolean paused = false, speaking = false, spoken = true, adjusting = false;
  public boolean headphonesConnected = false;
  public boolean speakerEnabled = false, headphonesRequired = false;
  public boolean updateAvailable = false;
  public String updateStatus = "";
  private boolean updateRequested = false;
  public String error;
  private final Library lib;
  private final Output out;
  private final Properties state = new Properties();
  private final Random random;
  private final BatteryAlerts batteryAlerts;
  public boolean batteryWarningVisible;
  public int batteryWarningLevel;
  private boolean batterySpeaking, batteryCommitted, deferredBoundary;
  private int batteryThreshold;
  private int token = 0;
  private boolean pendingMedia = false,
      mediaActive = false,
      resumeWithoutTitle = false,
      playingNight = false,
      backgroundAdvance = false;
  private int mediaToken, activeHome, lastCheckpoint;
  private boolean restartedTrack;
  private boolean exhausted, startRecorded;
  private final List<Integer> history = new ArrayList<Integer>();
  private int historyPos = -1;
  private final List<Integer> remaining = new ArrayList<Integer>();
  private int[] remainingSlot = new int[0];
  private String historyText = "";
  private boolean historyDirty = true;
  private long highestRecent = -1;

  private void resetShufflePool() {
    remaining.clear();
    remainingSlot = new int[active.tracks.size()];
    for (int i = 0; i < remainingSlot.length; i++) {
      remainingSlot[i] = i;
      remaining.add(i);
    }
    historyDirty = true;
  }

  private void addHistory(int index) {
    int slot = remainingSlot[index];
    if (slot < 0) return;
    int last = remaining.remove(remaining.size() - 1);
    if (slot < remaining.size()) {
      remaining.set(slot, last);
      remainingSlot[last] = slot;
    }
    remainingSlot[index] = -1;
    history.add(index);
    historyDirty = true;
  }

  private void restoreHistory(String stored) {
    history.clear();
    resetShufflePool();
    if (stored.isEmpty()) return;
    Map<String, Integer> byId = new HashMap<String, Integer>();
    for (int i = 0; i < active.tracks.size(); i++) {
      String id = active.tracks.get(i).id;
      if (!byId.containsKey(id)) byId.put(id, i);
    }
    for (String id : stored.split(",")) {
      Integer index = byId.get(id);
      if (index != null) addHistory(index);
    }
  }

  public Player(Library lib, Output out, Properties saved, long seed) {
    this(lib, out, saved, seed, false);
  }

  public Player(Library lib, Output out, Properties saved, long seed, boolean albumDetails) {
    this.albumDetails = albumDetails;
    setUpdateAvailable(false);
    this.lib = lib;
    this.out = out;
    this.random = new Random(seed);
    if (saved != null) state.putAll(saved);
    migrateGlobalVolume();
    routes.restore(state.getProperty("output", ""));
    trackSelection = Boolean.parseBoolean(state.getProperty("trackSelection", Boolean.toString(albumDetails)));
    batteryAlerts = new BatteryAlerts(state);
    spoken = Boolean.parseBoolean(state.getProperty("spoken", "true"));
    speakerEnabled = Boolean.parseBoolean(state.getProperty("speakerEnabled", "false"));
    maxVolume = number("maxVolume", 75, 0, 100);
    boolean migrate = !"1".equals(state.getProperty("headphonePolicyVersion"));
    if (migrate && maxVolume >= 80) maxVolume = 75;
    volume = number("volume", 70, 0, maxVolume);
    out.volume(volume);
    if (migrate) {
      state.setProperty("headphonePolicyVersion", "1");
      save();
    }
    gainCeiling = maxVolume;
  }

  private int number(String key, int def, int lo, int hi) {
    try {
      return Math.max(lo, Math.min(hi, Integer.parseInt(state.getProperty(key))));
    } catch (Exception e) {
      return Math.max(lo, Math.min(hi, def));
    }
  }

  private void migrateGlobalVolume() {
    // Once outputs have their own levels, volume is just the last active level.
    if (state.containsKey("output") || state.containsKey("initialVolume")) return;
    for (String key : state.stringPropertyNames())
      if (key.startsWith("volume.")) return;
    int level = number("volume", -1, -1, 30);
    if (level >= 0 && level < 30) state.setProperty("initialVolume", Integer.toString(level));
  }

  private String limitKey(String key) {
    // The jack cannot tell which accessory is attached, even with a named profile.
    if (key.startsWith("aux:")) key = "aux";
    return key.isEmpty() ? "maxVolume" : "maxVolume." + key;
  }

  public int limit(String key) {
    int fallback = number("maxVolume", 75, 0, 100);
    return key.isEmpty() ? fallback : number(limitKey(key), fallback, 0, 100);
  }

  public boolean customLimit(String key) {
    return !key.isEmpty() && state.containsKey(limitKey(key));
  }

  /** Empty key edits the default. A negative value clears an output override. */
  public void setLimit(String key, int percent) {
    if (percent < 0 && !key.isEmpty()) state.remove(limitKey(key));
    else state.setProperty(limitKey(key), Integer.toString(Math.max(0, Math.min(100, percent))));
    applyLimit();
    save();
  }

  void applyLimit() {
    maxVolume = limit(routes.selected());
    gainCeiling = Math.min(gainCeiling, maxVolume);
    volume = Math.min(volume, maxVolume);
    out.volume(volume);
  }

  void restoreLevel(String key) {
    maxVolume = limit(key);
    int initial = number("initialVolume", 30, 0, 30);
    volume = number("volume." + key, initial, 0, maxVolume);
    gainCeiling = number("gainCeiling." + key, maxVolume, volume, maxVolume);
    out.volume(volume);
  }

  private void forgetLevel(String key) {
    state.remove("volume." + key);
    state.remove("gainCeiling." + key);
  }

  private void rememberLevel() {
    String key = routes.selected();
    if (key.isEmpty()) return;
    state.setProperty("volume." + key, Integer.toString(volume));
    state.setProperty("gainCeiling." + key, Integer.toString(gainCeiling));
  }

  private void save() {
    rememberLevel();
    batteryAlerts.save(state);
    if (routes.managed()) state.setProperty("output", routes.last());
    state.setProperty("trackSelection", Boolean.toString(trackSelection));
    state.setProperty("spoken", Boolean.toString(spoken));
    state.setProperty("speakerEnabled", Boolean.toString(speakerEnabled));
    // During migration maxVolume is the default. After startup it belongs to
    // the selected output and only setLimit may change the stored default.
    if (!routes.managed()) state.setProperty("maxVolume", Integer.toString(maxVolume));
    state.setProperty("volume", Integer.toString(volume));
    if (!provisionalTrack && active != null && track >= 0 && track < active.tracks.size()) {
      state.setProperty("bookmark." + active.id + ".track", active.tracks.get(track).id);
      state.setProperty("bookmark." + active.id + ".index", Integer.toString(track));
      state.setProperty("bookmark." + active.id + ".position", Integer.toString(positionMs));
    }
    if (active != null && active.kind.equals("mix")) {
      if (historyDirty) {
        StringBuilder h = new StringBuilder();
        for (Integer i : history) {
          if (i >= 0 && i < active.tracks.size()) {
            if (h.length() > 0) h.append(',');
            h.append(active.tracks.get(i).id);
          }
        }
        historyText = h.toString();
        historyDirty = false;
      }
      state.setProperty("shuffle." + active.id + ".history", historyText);
      state.setProperty("shuffle." + active.id + ".position", Integer.toString(historyPos));
      state.setProperty("shuffle." + active.id + ".exhausted", Boolean.toString(exhausted));
    }
    Properties p = new Properties();
    p.putAll(state);
    out.save(p);
  }

  public void checkpoint() {
    save();
  }
  /** Called only after the matching media actually starts, never for a voice clip. */
  public void started(int t) {
    if (batterySpeaking && t == token && !batteryCommitted) {
      batteryCommitted = true;
      batteryWarningVisible = true;
      batteryWarningLevel = batteryThreshold;
      if (batteryAlerts.commit(batteryThreshold)) save();
      return;
    }
    if (mediaActive && t == mediaToken && t == token && !startRecorded) {
      startRecorded = true;
      provisionalTrack = false;
      state.setProperty("lastShelf", Integer.toString(activeHome));
      markRecent();
      save();
    }
  }

  private void cancel() {
    announceHome = testing = false;
    ++token;
    out.stop();
    speaking = false;
    batterySpeaking = false;
    batteryWarningVisible = false;
    batteryWarningLevel = 0;
    batteryCommitted = false;
    batteryThreshold = 0;
    deferredBoundary = false;
    pendingMedia = false;
    mediaActive = false;
  }

  private void announce(String clip, boolean thenMedia) {
    boolean audible =
        spoken && (routes.managed() ? outputReady() : headphonesConnected) && clip != null && !clip.isEmpty() && out.exists(clip);
    if (!thenMedia && !audible) return;
    // Focus speech borrows the paused decoder. Reopen the recording at its saved time on Play.
    if (!thenMedia && mediaActive && paused) resumeWithoutTitle = true;
    cancel();
    pendingMedia = thenMedia;
    if (audible) {
      speaking = true;
      out.play(clip, true, 0, token);
    } else if (thenMedia) startMedia();
  }

  private void startMedia() {
    if (!outputReady()) {
      paused = true;
      headphonesRequired = true;
      save();
      return;
    }
    headphonesRequired = false;
    pendingMedia = false;
    resumeWithoutTitle = false;
    speaking = false;
    if (active == null || track < 0 || track >= active.tracks.size()) return;
    String path = active.tracks.get(track).path;
    if (!out.exists(path)) {
      error = "Track unavailable";
      if (playingNight && startRecorded) {
        paused = true;
        save();
      } else advanceMissing();
      return;
    }
    error = null;
    mediaActive = true;
    lastCheckpoint = positionMs;
    mediaToken = ++token;
    out.play(path, false, positionMs, mediaToken);
  }

  private void advanceMissing() {
    positionMs = 0;
    if (chooseNext()) begin();
    else {
      cancel();
      paused = true;
      exhausted = active.kind.equals("mix");
      save();
    }
  }

  private void restoreListeningPlace() {
    String id = state.getProperty("bookmark." + active.id + ".track");
    if (id != null)
      for (int i = 0; i < active.tracks.size(); i++) {
        if (active.tracks.get(i).id.equals(id)) {
          track = i;
          break;
        }
      }
    positionMs = number("bookmark." + active.id + ".position", 0, 0, Integer.MAX_VALUE);
    if (active.kind.equals("mix")) {
      String stored = state.getProperty("shuffle." + active.id + ".history", "");
      restoreHistory(stored);
      if (history.isEmpty()) addHistory(track);
      historyPos = number("shuffle." + active.id + ".position", 0, 0, history.size() - 1);
      exhausted =
          Boolean.parseBoolean(state.getProperty("shuffle." + active.id + ".exhausted", "false"));
    }
  }

  private void begin() { begin(false); }

  private void begin(boolean boundary) {
    if (active == null || active.tracks.isEmpty()) return;
    previousPress = -1;
    restartedTrack = false;
    // A reopened decoder after focus speech still belongs to the same episode.
    startRecorded = false;
    resumeWithoutTitle = false;
    cancel();
    if (!outputReady()) {
      paused = true;
      headphonesRequired = true;
      deferredBoundary = boundary;
      save();
      return;
    }
    headphonesRequired = false;
    while (!out.exists(active.tracks.get(track).path)) {
      error = "Track unavailable";
      positionMs = 0;
      if (!chooseNext()) {
        paused = true;
        restoreListeningPlace();
        return;
      }
    }
    error = null;
    paused = false;
    durationMs = 0;
    int warning = boundary ? batteryAlerts.pending() : 0;
    String clip = warning == 0 ? null : "voice/battery" + warning + ".mp3";
    if (clip != null && out.exists(clip)) {
      pendingMedia = true;
      speaking = true;
      batterySpeaking = true;
      batteryCommitted = false;
      batteryThreshold = warning;
      out.play(clip, true, 0, token);
    } else announce(active.tracks.get(track).clip, true);
  }

  private boolean chooseNext() {
    if (active.kind.equals("mix")) {
      if (historyPos + 1 < history.size()) {
        track = history.get(++historyPos);
        return true;
      }
      if (remaining.isEmpty()) return false;
      track = remaining.get(random.nextInt(remaining.size()));
      addHistory(track);
      historyPos++;
      return true;
    }
    if (track + 1 >= active.tracks.size()) return false;
    track++;
    return true;
  }

  private void shelfFor() {
    shelf = new ArrayList<Library.Cover>();
    for (Library.Cover c : lib.covers)
      if (home == 0 && (c.kind.equals("story") || c.kind.equals("night"))
          || home == 1 && (c.kind.equals("album") || c.kind.equals("mix"))
          || home == 2 && c.kind.equals("night")
          || home == 3 && c.kind.equals("book")) shelf.add(c);
    final Properties p = state;
    Collections.sort(
        shelf,
        new Comparator<Library.Cover>() {
          public int compare(Library.Cover a, Library.Cover b) {
            long x = recency(p, a.id), y = recency(p, b.id);
            if (x == y && x == 0 && a.kind.equals("mix") != b.kind.equals("mix"))
              return a.kind.equals("mix") ? -1 : 1;
            return x == y ? 0 : x > y ? -1 : 1;
          }
        });
    selected = 0;
    if (active != null)
      for (int i = 0; i < shelf.size(); i++) if (shelf.get(i).id.equals(active.id)) selected = i;
  }

  private static long recency(Properties p, String id) {
    try {
      return Long.parseLong(p.getProperty("recent." + id, "0"));
    } catch (Exception e) {
      return 0;
    }
  }

  private long mostRecent() {
    // Saved books may still be waiting for discovery when the first recording starts.
    if (highestRecent < 0) {
      highestRecent = 0;
      for (String key : state.stringPropertyNames()) {
        if (key.startsWith("recent."))
          highestRecent =
              Math.max(highestRecent, recency(state, key.substring("recent.".length())));
      }
    }
    return highestRecent;
  }

  private void markRecent() {
    long next = mostRecent() + 1;
    state.setProperty("recent." + active.id, Long.toString(next));
    // Preserve the original scan behavior in the pathological overflow case.
    highestRecent = next < 0 ? -1 : next;
  }

  private void open(Library.Cover c, int selectedTrack) {
    if (routes.managed() && !outputReady()) {
      routes.request(c, selectedTrack);
      return;
    }
    open(c, selectedTrack, false);
  }

  void open(Library.Cover c, int selectedTrack, boolean hold) {
    save();
    cancel();
    backgroundAdvance = false;
    waitingForPlay = hold;
    active = c;
    activeHome = home;
    exhausted = false;
    playingNight = home == 2;
    track = 0;
    positionMs = 0;
    String id = state.getProperty("bookmark." + c.id + ".track");
    if (id != null) {
      boolean found = false;
      for (int i = 0; i < c.tracks.size(); i++)
        if (c.tracks.get(i).id.equals(id)) {
          track = i;
          positionMs = number("bookmark." + c.id + ".position", 0, 0, Integer.MAX_VALUE);
          found = true;
          break;
        }
      if (!found && !c.tracks.isEmpty()) {
        track = number("bookmark." + c.id + ".index", 0, 0, c.tracks.size() - 1);
        positionMs = 0;
      }
    }
    history.clear();
    historyPos = 0;
    if (c.kind.equals("mix")
        && Boolean.parseBoolean(state.getProperty("shuffle." + c.id + ".exhausted", "false"))) {
      state.remove("shuffle." + c.id + ".history");
      state.setProperty("shuffle." + c.id + ".exhausted", "false");
    }
    if (c.kind.equals("mix")) {
      String h = state.getProperty("shuffle." + c.id + ".history", "");
      restoreHistory(h);
      if (!history.isEmpty()) {
        historyPos = number("shuffle." + c.id + ".position", 0, 0, history.size() - 1);
        track = history.get(historyPos);
      }
    }
    if (history.isEmpty()) {
      if (c.kind.equals("mix")) {
        positionMs = 0;
        if (!c.tracks.isEmpty()) {
          track = random.nextInt(c.tracks.size());
          addHistory(track);
        }
      } else history.add(track);
    }
    if (selectedTrack >= 0 && selectedTrack < c.tracks.size()) {
      track = selectedTrack;
      positionMs = 0;
    }
    activeFromDetail = screen == DETAIL;
    // A track picker choice may be blocked even at the final audio route check.
    provisionalTrack = selectedTrack >= 0;
    screen = PLAYBACK;
    if (c.tracks.isEmpty()) {
      error = "No tracks";
      return;
    }
    if (hold) {
      startRecorded = false;
      resumeWithoutTitle = false;
      paused = true;
      durationMs = 0;
    } else begin();
  }

  public void holdPlay() {
    if (!routes.visible()) routes.manual();
  }

  public boolean diagnostics, testing;
  String jack = "Unknown", bluetoothAudio = "Unknown";
  private static final String SAMPLE = "voice/home0.mp3";
  private boolean testFailed;

  public boolean adjustingLimit() {
    return screen == SETTINGS && adjusting && focusedSetting() == Choice.LIMIT;
  }

  String testHint() {
    if (!outputReady()) return "Choose an output first";
    if (muteReason() != null) return muteReason();
    if (testing) return "Testing…";
    if (testFailed || !out.exists(SAMPLE)) return "Test sound unavailable";
    return "Test sound";
  }

  private void testSound() {
    if (testing || !outputReady() || muteReason() != null || !out.exists(SAMPLE)) return;
    pauseForSafety();
    if (mediaActive || pendingMedia) resumeWithoutTitle = true;
    cancel();
    testing = speaking = true;
    out.play(SAMPLE, true, 0, token);
  }

  public void center() {
    if (selector.visible()) { selector.center(); return; }
    if (diagnostics) { testSound(); return; }
    if (screen == HOME && home == 4) {
      holdPlay();
      return;
    }
    if (speaking && !pendingMedia) cancel();
    if (screen == HOME) {
      shelfFor();
      screen = SHELF;
    } else if (screen == SHELF) {
      if (!shelf.isEmpty()) {
        Library.Cover choice = shelf.get(selected);
        if (trackSelection && (choice.kind.equals("album")
            || choice.kind.equals("story") || choice.kind.equals("night"))) {
          detailCover = choice;
          detailSelected = 0;
          screen = DETAIL;
        } else open(choice, -1);
      }
    } else if (screen == DETAIL) {
      if (detailCover != null && !detailCover.tracks.isEmpty()) {
        // Albums start at track one. Shows keep their shared listening place.
        int first = detailCover.kind.equals("album") ? 0 : -1;
        open(detailCover, detailSelected == 0 ? first : detailSelected - 1);
      }
    } else if (screen == PLAYBACK) playPause();
    else if (screen == SETTINGS) focusedSetting().select(this);
    else if (screen == BLUETOOTH) screen = SETTINGS;
  }

  void showNowPlaying() {
    selector.dismissArrival();
    diagnostics = false;
    if (adjusting) toggleAdjustment();
    screen = PLAYBACK;
  }

  private void toggleAdjustment() {
    adjusting = !adjusting;
    save();
  }

  public Choice focusedSetting() { return settings.focused(); }

  public boolean adjustingVolume() { return adjusting && focusedSetting() == Choice.VOLUME; }

  public void setUpdateAvailable(boolean available) {
    if (updateAvailable == available) return;
    updateAvailable = available;
    if (!available) updateRequested = false;
    settings.refreshSystem();
  }

  void soundCheck() {
    pauseForSafety();
    diagnostics = true;
    testFailed = false;
  }

  public boolean consumeUpdateRequest() {
    boolean result = updateRequested;
    updateRequested = false;
    return result;
  }

  /** Called from the sticky battery receiver on the main thread. */
  public void batteryStatus(int percent, boolean charging) {
    if (batteryAlerts.update(percent, charging)) save();
    if (charging && batterySpeaking) {
      boolean continueMedia = pendingMedia && !paused;
      cancel();
      if (continueMedia) announce(active.tracks.get(track).clip, true);
      else if (active != null) { pendingMedia = true; paused = true; }
    }
  }

  /** Refresh a visible book shelf after background discovery without reordering focus. */
  public void refreshBookShelf() {
    if (screen != SHELF || home != 3) return;
    String previous = selected < shelf.size() ? shelf.get(selected).id : null;
    shelfFor();
    if (previous != null) for (int i = 0; i < shelf.size(); i++)
      if (shelf.get(i).id.equals(previous)) { selected = i; break; }
  }

  /** Route loss cancels spoken audio and holds its pending media until explicit Play. */
  public void setHeadphonesConnected(boolean connected) {
    boolean lost = headphonesConnected && !connected;
    headphonesConnected = connected;
    if (connected) headphonesRequired = false;
    else if (lost && !speakerEnabled) headphonesRequired = true;
    if (!connected && speaking && (lost || !batterySpeaking)) {
      boolean holdMedia = pendingMedia;
      boolean retryBoundary = batterySpeaking && !batteryCommitted;
      cancel();
      if (holdMedia) {
        pendingMedia = true;
        deferredBoundary = retryBoundary;
        paused = true;
        save();
      }
    } else if (lost) {
      pauseForSafety();
    }
  }

  /** Called when a prepared output fails the final live route check. */
  public void audioRouteUnavailable() {
    if (routes.managed()) {
      routes.observe("", routes.now());
      return;
    }
    setHeadphonesConnected(false);
    if (!speakerEnabled) {
      headphonesRequired = true;
      pauseForSafety();
    }
  }

  /** Pause active audio without resuming it when a route is changed or lost. */
  public void pauseForSafety() {
    selector.dismissArrival();
    batteryWarningVisible = false;
    if (speaking && !pendingMedia) {
      cancel();
      return;
    }
    if (!paused && (mediaActive || pendingMedia)) {
      paused = true;
      if (mediaActive || speaking) out.pause();
      save();
    }
  }

  public void dismissBatteryWarning() { batteryWarningVisible = false; }

  // A muted or quieter route must not overwrite the saved listening preference.
  private int deviceVolume = 100;

  private String systemLevel = "Unknown";

  public String systemLevel() { return systemLevel; }

  public String muteState() {
    if (volume == 0 || deviceVolume == 0) return "Yes";
    return systemLevel.equals("Unknown") ? "Unknown" : "No";
  }

  void setDeviceVolume(int percent, String level) {
    systemLevel = level;
    deviceVolume = percent;
  }

  public int listeningVolume() {
    return speakerEnabled || headphonesConnected ? Math.min(volume, deviceVolume) : volume;
  }

  /** Identify the setting to check first when a track is running silently. */
  public String muteReason() {
    if (maxVolume == 0) return "Limit 0%";
    if (volume == 0) return "Volume 0%";
    return listeningVolume() == 0 ? "Device muted" : null;
  }

  public void wheel(int d) {
    if (selector.visible()) { selector.wheel(d); return; }
    if (diagnostics) return;
    if (d == 0 || (screen == PLAYBACK && headphonesRequired)) return;
    if ((screen == HOME || screen == SHELF || screen == DETAIL) && speaking && !pendingMedia) cancel();
    if (screen == HOME) {
      home = (int) (((long) home + d % 5 + 5) % 5);
    } else if (screen == SHELF && !shelf.isEmpty()) {
      selected = (int) (((long) selected + d % shelf.size() + shelf.size()) % shelf.size());
    } else if (screen == DETAIL && detailCover != null) {
      int count = detailCover.tracks.size() + 1;
      detailSelected = (int) (((long) detailSelected + d % count + count) % count);
    } else if (screen == SETTINGS) {
      if (adjusting) focusedSetting().adjust(this, d);
      else setting = Math.max(0, Math.min(settings.count() - 1, setting + d));
    }
  }

  public void dwell() {
    if (routes.visible() || announceHome || (mediaActive && !paused) || pendingMedia) return;
    if (screen == HOME) announce("voice/home" + home + ".mp3", false);
    else if (screen == SHELF && !shelf.isEmpty()) announce(shelf.get(selected).clip, false);
    else if (screen == DETAIL && detailCover != null)
      announce(detailSelected == 0 ? detailCover.clip : detailCover.tracks.get(detailSelected - 1).clip, false);
  }

  public void menu() {
    if (selector.visible()) { selector.menu(); return; }
    if (diagnostics) {
      if (testing) cancel();
      diagnostics = false;
      return;
    }
    if (screen == PLAYBACK) {
      if (pendingMedia && !backgroundAdvance) {
        cancel();
        paused = true;
      }
      home = activeHome;
      shelfFor();
      if (!headphonesRequired && trackSelection && activeFromDetail && active != null) {
        detailCover = active;
        detailSelected = track + 1;
        screen = DETAIL;
      } else {
        screen = SHELF;
      }
    } else if (screen == DETAIL) {
      screen = SHELF;
      if (speaking && !pendingMedia) cancel();
    } else if (screen == SHELF) {
      screen = HOME;
      if (speaking && !pendingMedia) cancel();
    } else if (screen == BLUETOOTH) {
      screen = SETTINGS;
    } else if (screen == SETTINGS) {
      if (adjusting) toggleAdjustment();
      else if (!settings.back()) screen = HOME;
    }
  }

  public void holdMenu() {
    if (adjustingLimit() && !selector.visible()) {
      toggleAdjustment();
      soundCheck();
      return;
    }
    if (screen == HOME) {
      if (routes.visible()) routes.skip();
      if (speaking && !pendingMedia) cancel();
      screen = SETTINGS;
      settings.home();
    }
  }

  public void playPause() {
    if (routes.visible()) return;
    if (selector.visible()) {
      pauseForSafety();
      return;
    }
    if (routes.managed() && !outputReady() && screen != SETTINGS && screen != BLUETOOTH) {
      if (!routes.visible()) routes.request(null, -1);
      return;
    }
    if (screen == SETTINGS) {
      center();
      return;
    }
    if (screen != PLAYBACK) {
      if (active != null) {
        if (speaking && !pendingMedia) cancel();
        home = activeHome;
        screen = PLAYBACK;
      }
      return;
    }
    toggleRecording();
  }

  public enum Command { PLAY, PAUSE, TOGGLE, NEXT, PREVIOUS }
  private long previousPress = -1;

  public void accessory(Command command, long elapsedMs) {
    if (command != Command.PREVIOUS) previousPress = -1;
    boolean playing = !paused && (mediaActive || pendingMedia);
    if (command == Command.PAUSE || (command == Command.TOGGLE && playing)) {
      cancelAutomaticResume();
      pauseForSafety();
      return;
    }
    if (!outputReady()) return;
    boolean skip = command == Command.NEXT || command == Command.PREVIOUS;
    if (skip && waitingForPlay) return;
    if (active == null) restoreLastRecording();
    if (active == null || active.tracks.isEmpty()) return;
    if (skip) {
      backgroundAdvance = false;
      if (command == Command.PREVIOUS && (previousPress < 0 || elapsedMs - previousPress > 3000)) {
        cancel();
        positionMs = 0;
        paused = false;
        startRecorded = false;
        startMedia();
        previousPress = elapsedMs;
      } else {
        previousPress = -1;
        moveTrack(command == Command.NEXT ? 1 : -1);
      }
      return;
    }
    if (playing) return;
    if (speaking && !pendingMedia) cancel();
    toggleRecording();
  }

  private void restoreLastRecording() {
    long latest = mostRecent();
    if (latest <= 0) return;
    for (Library.Cover cover : lib.covers) {
      long when = recency(state, cover.id);
      String id = state.getProperty("bookmark." + cover.id + ".track");
      if (when == latest) {
        for (Library.Track recording : cover.tracks)
          if (recording.id.equals(id)) active = cover;
        break;
      }
    }
    if (active == null) return;
    activeHome = active.kind.equals("book") ? 3
        : active.kind.equals("album") || active.kind.equals("mix") ? 1
        : active.kind.equals("night") && "2".equals(state.getProperty("lastShelf")) ? 2 : 0;
    playingNight = activeHome == 2;
    restoreListeningPlace();
    paused = true;
    resumeWithoutTitle = true;
  }


  private void toggleRecording() {
    if (speaking && !pendingMedia) cancel();
    if (active == null) return;
    if (!outputReady()) {
      headphonesRequired = true;
      pauseForSafety();
      return;
    }
    waitingForPlay = false;
    headphonesRequired = false;
    if ((pendingMedia || resumeWithoutTitle) && !speaking && paused) {
      boolean boundary = deferredBoundary;
      paused = false;
      if (boundary) begin(true);
      else startMedia();
      return;
    }
    if (speaking && pendingMedia) {
      if (!paused) {
        paused = true;
        batteryWarningVisible = false;
        out.pause();
      } else {
        paused = false;
        out.resume();
      }
      return;
    }
    if (!mediaActive) {
      boolean boundary = deferredBoundary;
      paused = false;
      if (exhausted && active.kind.equals("mix")) {
        history.clear();
        resetShufflePool();
        track = random.nextInt(active.tracks.size());
        addHistory(track);
        historyPos = 0;
        positionMs = 0;
        exhausted = false;
      }
      begin(boundary);
      return;
    }
    paused = !paused;
    if (paused) {
      out.pause();
      save();
    } else out.resume();
  }

  public void skip(int delta) {
    if (selector.visible()) { selector.wheel(delta); return; }
    if (screen == SETTINGS) {
      if (delta != 0) wheel(delta > 0 ? 1 : -1);
      return;
    }
    backgroundAdvance = false;
    if (delta == 0) return;
    if (screen == HOME || screen == SHELF || screen == DETAIL) {
      wheel(delta > 0 ? 1 : -1);
      return;
    }
    if (routes.managed() && !outputReady()) return;
    if (waitingForPlay || screen != PLAYBACK || headphonesRequired || active == null || active.tracks.isEmpty()) return;
    // A second press near the start can step back through the queue. Restart
    // the recording directly, without consuming shuffle history or a title.
    if (delta < 0 && mediaActive && !paused && positionMs > 0
        && (!restartedTrack || positionMs >= 3000)) {
      cancel();
      positionMs = 0;
      startRecorded = false;
      restartedTrack = true;
      startMedia();
      return;
    }
    moveTrack(delta);
  }

  private void moveTrack(int delta) {
    save();
    int next = track + (delta > 0 ? 1 : -1);
    if (active.kind.equals("mix")) {
      if (delta < 0) {
        if (historyPos <= 0) return;
        next = history.get(--historyPos);
        exhausted = false;
      } else if (historyPos + 1 < history.size()) next = history.get(++historyPos);
      else {
        if (remaining.isEmpty()) {
          resumeWithoutTitle = false;
          cancel();
          paused = true;
          exhausted = true;
          save();
          return;
        }
        next = remaining.get(random.nextInt(remaining.size()));
        addHistory(next);
        historyPos++;
      }
    }
    if (next < 0 || next >= active.tracks.size()) return;
    track = next;
    positionMs = 0;
    if (delta < 0) {
      while (!out.exists(active.tracks.get(track).path)) {
        if (active.kind.equals("mix")) {
          if (historyPos <= 0) {
            cancel();
            paused = true;
            error = "Track unavailable";
            restoreListeningPlace();
            return;
          }
          track = history.get(--historyPos);
        } else {
          if (track <= 0) {
            cancel();
            paused = true;
            error = "Track unavailable";
            restoreListeningPlace();
            return;
          }
          --track;
        }
      }
    }
    begin(true);
  }

  /** Media time to the next periodic save, measured from the start or last checkpoint. */
  long millisUntilCheckpoint() {
    return 15000L - (positionMs - lastCheckpoint);
  }

  public void progress(int position, int duration) {
    if (mediaActive) {
      positionMs = Math.max(0, position);
      durationMs = Math.max(0, duration);
      if (millisUntilCheckpoint() <= 0) {
        lastCheckpoint = positionMs;
        save();
      }
    }
  }

  public void complete(int t, boolean success) {
    if (t != token) return;
    if (speaking) {
      if (testing) {
        testFailed = !success;
        testing = false;
      }
      if (announceHome) {
        announceHome = false;
        speaking = false;
        if (screen == HOME) dwell();
        return;
      }
      boolean wasBattery = batterySpeaking;
      batteryWarningVisible = false;
      batteryWarningLevel = 0;
      speaking = false;
      batterySpeaking = false;
      if (pendingMedia) {
        if (paused) {
          pendingMedia = true;
          return;
        }
        if (wasBattery) announce(active.tracks.get(track).clip, true);
        else startMedia();
      }
      return;
    }
    if (!mediaActive || t != mediaToken) return;
    mediaActive = false;
    selector.tick(routes.now());
    if (paused) {
      // The decoder may have finished before its callback was delivered. Retire it
      // and save the next listening place without starting anything until Play.
      ++token;
      out.stop();
      positionMs = 0;
      if (!success) error = "Playback failed";
      boolean advanced = chooseNext();
      if (!advanced) exhausted = active.kind.equals("mix");
      deferredBoundary = advanced;
      save();
      return;
    }
    if (!success) {
      error = "Playback failed";
      if (playingNight && startRecorded) {
        paused = true;
        save();
        return;
      }
      positionMs = 0;
      if (chooseNext()) {
        begin(true);
      } else {
        paused = true;
        exhausted = active.kind.equals("mix");
        save();
      }
      return;
    }
    positionMs = 0;
    if (playingNight) {
      if (track + 1 < active.tracks.size()) track++;
      paused = true;
      save();
      return;
    }
    if (track + 1 >= active.tracks.size() && !active.kind.equals("mix")) {
      paused = true;
      save();
      return;
    }
    moveTrack(1);
    backgroundAdvance = true;
  }
}
