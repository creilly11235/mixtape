package app.mixtape.y1;

/** A live music route is evidence of availability, never consent to select it. */
public final class Routes {
  private final Player player;
  private String last = "", selected = "", detected = "";
  private boolean managed, visible, bypass;
  private long now, deadline;
  private boolean reconnecting;
  public boolean reconnecting() { return reconnecting; }
  public interface Radio {
    void request(String key, boolean automatic);
    void cancelRequest();
  }

  private Radio radio;
  private boolean resumeOnCancel;
  private String pending = "", failed = "";
  public void bind(Radio value) { radio = value; }
  public String pending() { return pending; }
  public String failed() { return failed; }

  void interrupt() {
    resumeOnCancel = false;
    reconnecting = false;
    if (radio != null && pending.isEmpty()) radio.cancelRequest();
  }

  public void bluetoothOn() {
    if (pending.isEmpty() && selected.isEmpty() && last.startsWith("bt:")
        && player.selector.allowed(last) && radio != null)
      radio.request(last, true);
  }

  public void wake(String key, long time) {
    observe(key, time);
    if (player.recordingPlaying()) player.showNowPlaying();
    else if (selected.isEmpty()) {
      if (!visible && !bypass) {
        if (player.selector.allowed(last) && ready(last)) select(last);
        else show();
      }
      if (!reconnecting) bluetoothOn();
    }
  }


  Routes(Player player) { this.player = player; }

  public String selected() { return selected; }
  public String detected() { return detected; }
  boolean cablePlugged() { return plugged; }
  public String last() { return last; }
  public boolean visible() { return visible; }
  public long now() { return now; }
  boolean managed() { return managed; }

  public boolean ready(String key) {
    if ("speaker".equals(key)) return player.speakerEnabled && key.equals(detected);
    if ("aux".equals(key) || key.startsWith("aux:")) return "aux".equals(detected);
    return key.startsWith("bt:") && key.length() > 3 && key.equals(detected);
  }

  public void startup(String key, long time) {
    managed = true;
    detected = key;
    now = time;
    if (player.selector.allowed(last) && ready(last)) {
      select(last);
      player.dwell();
    } else {
      show();
      bluetoothOn();
    }
  }

  void restore(String key) { last = key; }

  private void show() {
    visible = true;
    player.selector.open();
  }

  private void hide() {
    back();
    resumeOnCancel = false;
    requested = false;
    cover = null;
    visible = false;
    player.selector.close();
  }

  private void select(String key) {
    bypass = false;
    last = selected = key;
    player.requirePlay();
    player.headphonesConnected = !key.equals("speaker");
    player.headphonesRequired = false;
    player.restoreLevel(key);
    player.checkpoint();
  }

  private boolean requested;
  private Library.Cover cover;
  private int track;
  public boolean requested() { return requested; }

  void request(Library.Cover choice, int index) {
    requested = true;
    cover = choice;
    track = index;
    show();
    bluetoothOn();
  }

  public void manual() {
    back();
    if (visible) return;
    resumeOnCancel = player.recordingPlaying();
    player.pauseForSafety();
    show();
  }

  public void back() {
    failed = pending = "";
    reconnecting = false;
    if (radio != null) radio.cancelRequest();
  }

  public void cancel() {
    boolean resume = resumeOnCancel;
    hide();
    if (resume) player.resumeRecording();
  }

  public void retry() { if (!failed.isEmpty()) choose(failed); }

  public void choose(String key) {
    if (!visible || key.isEmpty()) return;
    back();
    if (ready(key)) {
      select(key);
      if (requested) {
        if (cover != null) player.open(cover, track, true);
        else if (player.active != null) player.screen = Player.PLAYBACK;
      }
      hide();
      player.selector.announceChoice(key);
    } else {
      pending = key;
      deadline = now + 10000;
      if (radio != null) radio.request(key, false);
    }
  }

  public void skip() {
    player.requirePlay();
    bypass = true;
    selected = "";
    player.applyLimit();
    player.headphonesConnected = false;
    hide();
  }

  void forgot(String id) {
    if (last.equals("bt:" + id)) last = "";
    if (last.equals("aux:" + id)) last = "aux";
    if (selected.equals("aux:" + id)) {
      selected = "aux";
      player.restoreLevel(selected);
    }
    if (selected.equals("bt:" + id)) observe("", now);
  }

  private boolean plugged;
  private java.util.Set<String> connected = new java.util.HashSet<String>();

  public void availability(boolean wired, java.util.List<BluetoothMenu.Device> devices, long time) {
    now = time;
    devices = player.pairedDevices(devices);
    player.selector.devices(devices);
    if (wired && !plugged && player.recordingPlaying()) player.selector.arrival("aux");
    if (!wired && plugged && player.selector.confirmingCable()) {
      resumeOnCancel = false;
      player.selector.open();
    }
    plugged = wired;
    java.util.Set<String> next = new java.util.HashSet<String>();
    for (BluetoothMenu.Device d : devices) {
      if (!d.connected) continue;
      next.add(d.id);
      if (!connected.contains(d.id) && player.recordingPlaying() && !selected.equals("bt:" + d.id))
        player.selector.arrival("bt:" + d.id);
    }
    connected = next;
  }

  public void observe(String key, long time) {
    detected = key;
    now = time;
    if (!selected.isEmpty() && !ready(selected)) {
      boolean interrupted = player.recordingPlaying();
      boolean lostBluetooth = selected.startsWith("bt:") && player.selector.allowed(selected);
      resumeOnCancel = false;
      selected = "";
      player.headphonesConnected = false;
      player.headphonesRequired = player.active != null;
      player.pauseForSafety();
      player.applyLimit();
      if (!visible && interrupted) {
        reconnecting = lostBluetooth;
        deadline = now + 5000;
        show();
        if (reconnecting) bluetoothOn();
      }
    }
    tick(time);
  }

  long nextDeadline() {
    return reconnecting || !pending.isEmpty() ? deadline : Long.MAX_VALUE;
  }

  public void tick(long time) {
    now = time;
    if (reconnecting) {
      if (now > deadline || (detected.startsWith("bt:") && !last.equals(detected))) interrupt();
      else if (player.selector.allowed(last) && ready(last)) {
        interrupt();
        select(last);
        hide();
        player.resumeRecording();
      } else if (now == deadline) interrupt();
    }
    if (!pending.isEmpty()) {
      if (now <= deadline && ready(pending)) choose(pending);
      else if (now >= deadline) {
        failed = pending;
        pending = "";
        if (radio != null) radio.cancelRequest();
      }
    }
    player.selector.tick(now);
  }
}
