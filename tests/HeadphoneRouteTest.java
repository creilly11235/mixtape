package app.mixtape.y1;

import android.bluetooth.BluetoothProfile;

/** Offline tests for API 17 music-route masks and disconnect transitions. */
public final class HeadphoneRouteTest {
  private static void check(boolean value) {
    if (!value) throw new AssertionError();
  }

  static final class Output implements Player.Output {
    int starts, pauses, resumes, token;
    boolean clip;
    String path;

    public void play(String path, boolean clip, int position, int token) {
      starts++;
      this.path = path;
      this.clip = clip;
      this.token = token;
    }

    public void stop() {}

    public void pause() {
      pauses++;
    }

    public void resume() {
      resumes++;
    }

    public void volume(int value) {}

    public boolean exists(String path) {
      return true;
    }

    public void save(java.util.Properties state) {}
  }

  private static void scenario(boolean noisyFirst, boolean alreadyPaused) throws Exception {
    String name = "wired-to-bluetooth noisyFirst=" + noisyFirst + " paused=" + alreadyPaused;
    HeadphoneRoute.noteWired(false);
    HeadphoneRoute.noteWired(true);
    HeadphoneRoute.noteBluetooth(false);
    HeadphoneRoute.noteBluetooth(true);
    HeadphoneRoute.observeRoute(false, false, 0);
    String tsv = "C\ts\tStory\t\tstory\t\nT\ts\tt\tTrack\ttrack.mp3\t\n";
    Library lib = Library.read(new java.io.ByteArrayInputStream(tsv.getBytes("UTF-8")));
    Output out = new Output();
    Player p = new Player(lib, out, new java.util.Properties(), 1);
    p.center();
    p.center();
    p.setHeadphonesConnected(HeadphoneRoute.observeRoute(true, false, 4));
    p.playPause();
    if (alreadyPaused) p.playPause();
    if (noisyFirst) HeadphoneRoute.noteNoisyAt(1000);
    HeadphoneRoute.noteWired(false);
    if (!noisyFirst) HeadphoneRoute.noteNoisyAt(1000);
    p.setHeadphonesConnected(HeadphoneRoute.observeRoute(true, false, 4));
    if (!p.paused) throw new AssertionError(name + ": loss did not pause");
    int starts = out.starts, resumes = out.resumes;
    String previous = out.path;
    p.playPause();
    if (!p.paused || out.starts != starts || out.resumes != resumes)
      throw new AssertionError(name + ": blocked play");
    for (int mask : new int[] {0, 2, 0x82}) {
      p.setHeadphonesConnected(HeadphoneRoute.observeRoute(false, true, mask));
      if (!p.paused || out.starts != starts || out.resumes != resumes)
        throw new AssertionError(name + ": ambiguous route " + mask);
    }
    p.setHeadphonesConnected(HeadphoneRoute.observeRoute(false, true, 0x80));
    if (!p.paused || out.starts != starts || out.resumes != resumes)
      throw new AssertionError(name + ": route gain autoplayed");
    p.playPause();
    if (p.paused
        || out.resumes != resumes + 1
        || out.starts != starts
        || !previous.equals(out.path))
      throw new AssertionError(name + ": explicit play did not resume previous track");
  }

  private static void speechHandoff(boolean fromWired) throws Exception {
    String name = fromWired ? "wired to Bluetooth speech" : "Bluetooth to wired speech";
    HeadphoneRoute.observeRoute(false, false, 0);
    HeadphoneRoute.noteWired(false);
    HeadphoneRoute.noteWired(true);
    HeadphoneRoute.noteBluetooth(false);
    HeadphoneRoute.noteBluetooth(true);
    int source = fromWired ? 4 : 0x80, target = fromWired ? 0x80 : 4;
    String tsv = "C\ts\tStory\t\tstory\t\nT\ts\tt\tTrack\ttrack.mp3\tvoice.mp3\n";
    Library lib = Library.read(new java.io.ByteArrayInputStream(tsv.getBytes("UTF-8")));
    Output out = new Output();
    Player p = new Player(lib, out, new java.util.Properties(), 1);
    p.setHeadphonesConnected(HeadphoneRoute.observeRoute(fromWired, !fromWired, source));
    p.center();
    p.center();
    if (!p.speaking || !out.clip) throw new AssertionError(name + ": title did not start");
    int stale = out.token, starts = out.starts;
    HeadphoneRoute.noteNoisyAt(4000);
    if (fromWired) HeadphoneRoute.noteWired(false);
    else HeadphoneRoute.noteBluetooth(false);
    p.setHeadphonesConnected(HeadphoneRoute.observeRoute(fromWired, !fromWired, source));
    p.complete(stale, true);
    if (!p.paused || out.starts != starts)
      throw new AssertionError(name + ": stale title completion started audio");
    p.setHeadphonesConnected(HeadphoneRoute.observeRoute(!fromWired, fromWired, target));
    if (!p.paused || out.starts != starts)
      throw new AssertionError(name + ": reconnect started audio");
    p.playPause();
    if (p.paused || out.starts != starts + 1 || out.clip || !"track.mp3".equals(out.path))
      throw new AssertionError(name + ": explicit play did not start track");
    p.setHeadphonesConnected(false);
    int resumes = out.resumes;
    p.setHeadphonesConnected(true);
    if (!p.paused || out.resumes != resumes)
      throw new AssertionError(name + ": reconnect resumed track");
    p.playPause();
    if (p.paused || out.resumes != resumes + 1)
      throw new AssertionError(name + ": explicit play did not resume track");
  }

  public static void main(String[] args) throws Exception {
    // A remembered pairing, an in-progress connection, or a stale profile after power-off
    // must not make the header look connected.
    check(!HeadphoneRoute.showBluetooth(true, BluetoothProfile.STATE_DISCONNECTED));
    check(!HeadphoneRoute.showBluetooth(true, BluetoothProfile.STATE_CONNECTING));
    check(HeadphoneRoute.showBluetooth(true, BluetoothProfile.STATE_CONNECTED));
    check(!HeadphoneRoute.showBluetooth(true, BluetoothProfile.STATE_DISCONNECTING));
    check(!HeadphoneRoute.showBluetooth(false, BluetoothProfile.STATE_CONNECTED));
    check(!HeadphoneRoute.showBluetooth(true, -1));
    // Noisy immediately blocks the prior route, while a different verified
    // private route can take over. A new physical connection can restore it.
    check(HeadphoneRoute.observeRoute(true, false, 0x4));
    HeadphoneRoute.noteNoisyAt(1000);
    check(!HeadphoneRoute.observeRoute(true, false, 0x4));
    check(HeadphoneRoute.observeRoute(false, true, 0x80));
    HeadphoneRoute.noteBluetooth(false);
    check(!HeadphoneRoute.observeRoute(false, true, 0x80));
    HeadphoneRoute.noteBluetooth(true);
    check(HeadphoneRoute.observeRoute(false, true, 0x80));
    check(!HeadphoneRoute.observeRoute(false, true, 0x82));
    HeadphoneRoute.noteWired(false);
    HeadphoneRoute.noteWired(true);
    check(HeadphoneRoute.observeRoute(true, false, 0x4));
    // Reverse handoff: a verified wired route takes over from Bluetooth.
    check(HeadphoneRoute.observeRoute(false, true, 0x80));
    HeadphoneRoute.noteBluetooth(false);
    HeadphoneRoute.noteNoisyAt(2000);
    check(!HeadphoneRoute.observeRoute(false, true, 0x80));
    check(HeadphoneRoute.observeRoute(true, false, 0x4));
    // Unplug and reconnect while Android still reports the old wired mask.
    HeadphoneRoute.noteWired(false);
    HeadphoneRoute.noteNoisyAt(3000);
    check(!HeadphoneRoute.observeRoute(true, false, 0x4));
    HeadphoneRoute.noteWired(true);
    check(HeadphoneRoute.observeRoute(true, false, 0x4));
    HeadphoneRoute.noteBluetooth(true);
    // A late noisy broadcast after handoff can be cleared only on an
    // explicit, settled and independently confirmed Bluetooth-only route.
    check(HeadphoneRoute.observeRoute(false, true, 0x80));
    HeadphoneRoute.noteNoisyAt(10000);
    check(!HeadphoneRoute.observeRoute(false, true, 0x80));
    check(!HeadphoneRoute.clearNoisyBluetooth(11000, true, true, 0x80));
    check(!HeadphoneRoute.clearNoisyBluetooth(13000, false, true, 0x80));
    check(!HeadphoneRoute.clearNoisyBluetooth(13000, true, false, 0x80));
    check(!HeadphoneRoute.clearNoisyBluetooth(13000, true, true, 0x84));
    check(!HeadphoneRoute.clearNoisyBluetooth(13000, true, true, 0x82));
    check(HeadphoneRoute.clearNoisyBluetooth(13000, true, true, 0x80));
    check(HeadphoneRoute.observeRoute(false, true, 0x80));
    HeadphoneRoute.noteBluetooth(false);
    HeadphoneRoute.noteNoisyAt(14000);
    check(!HeadphoneRoute.clearNoisyBluetooth(17000, true, true, 0x80));
    HeadphoneRoute.noteBluetooth(true);
    check(!HeadphoneRoute.routeQueryResult(true, true, null));
    check(!HeadphoneRoute.routeQueryResult(true, true, Integer.valueOf(0)));
    for (int bit : new int[] {0x4, 0x8}) {
      check(HeadphoneRoute.privateRoute(true, false, bit));
      check(!HeadphoneRoute.privateRoute(false, true, bit));
      check(!HeadphoneRoute.privateRoute(true, false, bit | 0x2));
    }
    for (int bit : new int[] {0x80, 0x100, 0x200}) {
      check(HeadphoneRoute.privateRoute(false, true, bit));
      check(!HeadphoneRoute.privateRoute(true, false, bit));
      check(!HeadphoneRoute.privateRoute(false, true, bit | 0x2));
    }
    check(!HeadphoneRoute.privateRoute(true, true, 0x4 | 0x40000000));
    check(!HeadphoneRoute.wiredLoss(0, true, true));
    check(HeadphoneRoute.wiredLoss(0, true, false));
    check(HeadphoneRoute.bluetoothLoss(2, 3));
    check(HeadphoneRoute.bluetoothLoss(2, 0));
    check(!HeadphoneRoute.bluetoothLoss(1, 0));
    for (int mask : new int[] {0x4, 0x80}) {
      String tsv = "C\ts\tStory\t\tstory\t\nT\ts\tt\tTrack\ttrack.mp3\t\n";
      Library library = Library.read(new java.io.ByteArrayInputStream(tsv.getBytes("UTF-8")));
      Output out = new Output();
      Player p = new Player(library, out, new java.util.Properties(), 1);
      p.center();
      p.center();
      check(p.paused && p.headphonesRequired && out.starts == 0);
      p.setHeadphonesConnected(
          HeadphoneRoute.routeQueryResult(mask == 4, mask == 0x80, Integer.valueOf(mask)));
      check(!p.headphonesRequired && p.paused && out.starts == 0);
      p.playPause();
      check(!p.paused && out.starts == 1);
      // A failed connection attempt is not loss of an existing audio route.
      if (HeadphoneRoute.bluetoothLoss(1, 0)) p.setHeadphonesConnected(false);
      check(!p.paused && out.pauses == 0);
      p.setHeadphonesConnected(false);
      check(p.paused && p.headphonesRequired && out.pauses == 1);
      p.playPause();
      check(p.paused && out.starts == 1);
    }
    for (boolean order : new boolean[] {false, true})
      for (boolean paused : new boolean[] {false, true}) scenario(order, paused);
    speechHandoff(true);
    speechHandoff(false);
    System.out.println("Headphone route policy tests passed");
  }
}
