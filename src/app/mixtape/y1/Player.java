package app.mixtape.y1;

import java.util.*;

/**
 * Pure player policy. Host calls progress while media is active and checkpoint on pause, lifecycle
 * stop and periodic intervals. Output.save must be atomic. Tokens invalidate obsolete callbacks;
 * clip failures release the media gate. Shelf speech is suppressed while media is active to
 * preserve background audio.
 */
public final class Player {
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
  public List<Library.Cover> shelf = new ArrayList<Library.Cover>();
  public Library.Cover active, detailCover;
  public int detailSelected;
  public final boolean albumDetails;
  public static final int TRACK_SELECTION_ROW = 5, UPDATE_ROW = 6;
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
    this.lib = lib;
    this.out = out;
    this.random = new Random(seed);
    if (saved != null) state.putAll(saved);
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
  }

  private int number(String key, int def, int lo, int hi) {
    try {
      return Math.max(lo, Math.min(hi, Integer.parseInt(state.getProperty(key))));
    } catch (Exception e) {
      return Math.max(lo, Math.min(hi, def));
    }
  }

  private void save() {
    batteryAlerts.save(state);
    state.setProperty("trackSelection", Boolean.toString(trackSelection));
    state.setProperty("spoken", Boolean.toString(spoken));
    state.setProperty("speakerEnabled", Boolean.toString(speakerEnabled));
    state.setProperty("maxVolume", Integer.toString(maxVolume));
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
      markRecent();
      save();
    }
  }

  private void cancel() {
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
        spoken && headphonesConnected && clip != null && !clip.isEmpty() && out.exists(clip);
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
    if (!headphonesConnected && !speakerEnabled) {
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
    restartedTrack = false;
    // A reopened decoder after focus speech still belongs to the same episode.
    startRecorded = false;
    resumeWithoutTitle = false;
    cancel();
    if (!headphonesConnected && !speakerEnabled) {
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

  private void markRecent() {
    // Saved books may still be waiting for discovery when the first recording starts.
    if (highestRecent < 0) {
      highestRecent = 0;
      for (String key : state.stringPropertyNames()) {
        if (key.startsWith("recent."))
          highestRecent =
              Math.max(highestRecent, recency(state, key.substring("recent.".length())));
      }
    }
    long next = highestRecent + 1;
    state.setProperty("recent." + active.id, Long.toString(next));
    // Preserve the original scan behavior in the pathological overflow case.
    highestRecent = next < 0 ? -1 : next;
  }

  private void open(Library.Cover c, int selectedTrack) {
    save();
    cancel();
    backgroundAdvance = false;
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
    begin();
  }

  public void center() {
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
    else if (screen == SETTINGS && setting == 4) {
      spoken = !spoken;
      save();
    } else if (screen == SETTINGS && (setting == 0 || setting == 1)) {
      adjusting = !adjusting;
      save();
    } else if (screen == SETTINGS && setting == 2) {
      pauseForSafety();
      screen = BLUETOOTH;
    } else if (screen == BLUETOOTH) {
      screen = SETTINGS;
      setting = 2;
    } else if (screen == SETTINGS && setting == 3) {
      speakerEnabled = !speakerEnabled;
      if (!speakerEnabled && !headphonesConnected) {
        pauseForSafety();
        headphonesRequired = active != null;
      }
      if (speakerEnabled) headphonesRequired = false;
      save();
    } else if (screen == SETTINGS && setting == TRACK_SELECTION_ROW) {
      trackSelection = !trackSelection;
      save();
    } else if (screen == SETTINGS && setting == UPDATE_ROW && updateAvailable) {
      updateRequested = true;
    } else if (screen == SETTINGS) {
      if (adjusting) { adjusting = false; save(); }
      else screen = HOME;
    }
  }

  /** Keep Done focused if a newly verified update appears asynchronously. */
  public void setUpdateAvailable(boolean available) {
    if (updateAvailable == available) return;
    if (screen == SETTINGS && setting == UPDATE_ROW && !updateAvailable && available) setting = UPDATE_ROW + 1;
    if (!available && setting > UPDATE_ROW) setting = UPDATE_ROW;
    updateAvailable = available;
    if (!available) updateRequested = false;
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
    setHeadphonesConnected(false);
    if (!speakerEnabled) {
      headphonesRequired = true;
      pauseForSafety();
    }
  }

  /** Pause active audio without resuming it when a route is changed or lost. */
  public void pauseForSafety() {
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

  public void wheel(int d) {
    if (d == 0 || (screen == PLAYBACK && headphonesRequired)) return;
    if ((screen == HOME || screen == SHELF || screen == DETAIL) && speaking && !pendingMedia) cancel();
    if (screen == HOME) {
      home = (int) (((long) home + d % 4 + 4) % 4);
    } else if (screen == SHELF && !shelf.isEmpty()) {
      selected = (int) (((long) selected + d % shelf.size() + shelf.size()) % shelf.size());
    } else if (screen == DETAIL && detailCover != null) {
      int count = detailCover.tracks.size() + 1;
      detailSelected = (int) (((long) detailSelected + d % count + count) % count);
    } else if (screen == SETTINGS) {
      if (adjusting) {
        if (setting == 0) volume = Math.max(0, Math.min(maxVolume, volume + d));
        else maxVolume = Math.max(0, Math.min(100, maxVolume + d));
        volume = Math.min(volume, maxVolume);
        out.volume(volume);
      } else setting = Math.max(0, Math.min(updateAvailable ? UPDATE_ROW + 1 : UPDATE_ROW, setting + d));
    }
  }

  public void dwell() {
    if ((mediaActive && !paused) || pendingMedia) return;
    if (screen == HOME) announce("voice/home" + home + ".mp3", false);
    else if (screen == SHELF && !shelf.isEmpty()) announce(shelf.get(selected).clip, false);
    else if (screen == DETAIL && detailCover != null)
      announce(detailSelected == 0 ? detailCover.clip : detailCover.tracks.get(detailSelected - 1).clip, false);
  }

  public void menu() {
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
      setting = 2;
    } else if (screen == SETTINGS) {
      if (adjusting) { adjusting = false; save(); }
      else screen = HOME;
    }
  }

  public void holdMenu() {
    if (screen == HOME) {
      if (speaking && !pendingMedia) cancel();
      screen = SETTINGS;
      setting = 0;
    }
  }

  public void playPause() {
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
    if (active == null) return;
    if (!headphonesConnected && !speakerEnabled) {
      headphonesRequired = true;
      pauseForSafety();
      return;
    }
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
    if (screen != PLAYBACK || headphonesRequired || active == null || active.tracks.isEmpty()) return;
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

  public void progress(int position, int duration) {
    if (mediaActive) {
      positionMs = Math.max(0, position);
      durationMs = Math.max(0, duration);
      if (positionMs - lastCheckpoint >= 15000) {
        lastCheckpoint = positionMs;
        save();
      }
    }
  }

  public void complete(int t, boolean success) {
    if (t != token) return;
    if (speaking) {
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
    int prior = screen;
    screen = PLAYBACK;
    skip(1);
    screen = prior;
    backgroundAdvance = true;
  }
}
