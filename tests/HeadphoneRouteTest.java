package app.mixtape.y1;

/** Offline tests for API 17 music-route masks and disconnect transitions. */
public final class HeadphoneRouteTest {
  private static final MediaRoute route = new MediaRoute();

  private static boolean connected(boolean wired, boolean bt, int mask) {
    return route.observe(wired, bt, mask) != MediaRoute.Output.NONE;
  }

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
    route.noteWired(false);
    route.noteWired(true);
    route.noteBluetooth(false);
    route.noteBluetooth(true);
    connected(false, false, 0);
    String tsv = "C\ts\tStory\t\tstory\t\nT\ts\tt\tTrack\ttrack.mp3\t\n";
    Library lib = Library.read(new java.io.ByteArrayInputStream(tsv.getBytes("UTF-8")));
    Output out = new Output();
    Player p = new Player(lib, out, new java.util.Properties(), 1);
    p.center();
    p.center();
    p.setHeadphonesConnected(connected(true, false, 4));
    p.playPause();
    if (alreadyPaused) p.playPause();
    if (noisyFirst) route.noteNoisyAt(1000);
    route.noteWired(false);
    if (!noisyFirst) route.noteNoisyAt(1000);
    p.setHeadphonesConnected(connected(true, false, 4));
    if (!p.paused) throw new AssertionError(name + ": loss did not pause");
    int starts = out.starts, resumes = out.resumes;
    String previous = out.path;
    p.playPause();
    if (!p.paused || out.starts != starts || out.resumes != resumes)
      throw new AssertionError(name + ": blocked play");
    for (int mask : new int[] {0, 2, 0x82}) {
      p.setHeadphonesConnected(connected(false, true, mask));
      if (!p.paused || out.starts != starts || out.resumes != resumes)
        throw new AssertionError(name + ": ambiguous route " + mask);
    }
    p.setHeadphonesConnected(connected(false, true, 0x80));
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
    connected(false, false, 0);
    route.noteWired(false);
    route.noteWired(true);
    route.noteBluetooth(false);
    route.noteBluetooth(true);
    int source = fromWired ? 4 : 0x80, target = fromWired ? 0x80 : 4;
    String tsv = "C\ts\tStory\t\tstory\t\nT\ts\tt\tTrack\ttrack.mp3\tvoice.mp3\n";
    Library lib = Library.read(new java.io.ByteArrayInputStream(tsv.getBytes("UTF-8")));
    Output out = new Output();
    Player p = new Player(lib, out, new java.util.Properties(), 1);
    p.setHeadphonesConnected(connected(fromWired, !fromWired, source));
    p.center();
    p.center();
    if (!p.speaking || !out.clip) throw new AssertionError(name + ": title did not start");
    int stale = out.token, starts = out.starts;
    route.noteNoisyAt(4000);
    if (fromWired) route.noteWired(false);
    else route.noteBluetooth(false);
    p.setHeadphonesConnected(connected(fromWired, !fromWired, source));
    p.complete(stale, true);
    if (!p.paused || out.starts != starts)
      throw new AssertionError(name + ": stale title completion started audio");
    p.setHeadphonesConnected(connected(!fromWired, fromWired, target));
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

  private static void missedInsertion() throws Exception {
    MediaRoute startup = new MediaRoute();
    Output out = new Output();
    String tsv = "C\ts\tShow\t\tstory\t\nT\ts\te\tEpisode\te.mp3\t\n";
    Player player = new Player(Library.read(new java.io.ByteArrayInputStream(tsv.getBytes("UTF-8"))),
        out, new java.util.Properties(), 1);
    // Start unplugged. A delayed disconnect arrives after the music mask changes.
    startup.observe(false, false, 2);
    startup.noteWired(false);
    check(startup.needsWiredCheck(100));
    startup.reconcileWired(100, true, true, 4);
    check(startup.observe(true, false, 4) == MediaRoute.Output.NONE);
    startup.reconcileWired(100, false, false, 4);
    check(startup.observe(false, false, 4) == MediaRoute.Output.NONE);
    // Android's sticky state changes but our receiver misses the insertion.
    startup.reconcileWired(3000, true, false, 4);
    startup.reconcileWired(3050, true, true, 6);
    check(startup.observe(true, false, 4) == MediaRoute.Output.NONE);
    startup.reconcileWired(3100, true, true, 4);
    player.setHeadphonesConnected(startup.observe(true, false, 4) == MediaRoute.Output.WIRED);
    player.center();
    player.center();
    if (player.headphonesRequired || out.starts != 1)
      throw new AssertionError("Connect headphones after a confirmed post-startup insertion");
    // A2DP can take over immediately, with no noisy event or speaker mask.
    check(startup.noteWired(false));
    player.pauseForSafety();
    check(startup.observe(false, true, 0x80) == MediaRoute.Output.BLUETOOTH);
    player.setHeadphonesConnected(true);
    check(player.paused && out.resumes == 0);
    check(!startup.noteWired(false));
    startup.reconcileWired(3200, true, true, 4);
    check(startup.observe(true, false, 4) == MediaRoute.Output.NONE);
  }

  public static void main(String[] args) throws Exception {
    missedInsertion();
    // The unplug broadcast may be missed between the noisy event and reinsertion.
    check(connected(true, false, 4));
    route.noteNoisyAt(100);
    check(!connected(true, false, 4));
    route.noteWired(true);
    if (!connected(true, false, 4))
      throw new AssertionError("Valid insertion still shows disconnected");
    route.noteNoisyAt(200);
    route.reconcileWired(2199, true, true, 4);
    check(!connected(true, false, 4));
    route.reconcileWired(2200, false, true, 4);
    route.reconcileWired(2200, true, false, 4);
    route.reconcileWired(2200, true, true, 6);
    check(!connected(true, false, 4));
    route.reconcileWired(2200, true, true, 4);
    check(route.observe(true, true, 4) == MediaRoute.Output.WIRED);
    check(route.observe(true, true, 0x80) == MediaRoute.Output.BLUETOOTH);
    check(route.observe(true, true, 0x84) == MediaRoute.Output.NONE);
    route.noteWired(false);
    route.noteNoisyAt(300);
    route.reconcileWired(2500, true, true, 4);
    check(!connected(true, false, 4));
    route.noteWired(true);
    check(!connected(true, false, 2));
    check(connected(true, false, 8));
    // Noisy immediately blocks the prior route, while a different verified
    // private route can take over. A new physical connection can restore it.
    check(connected(true, false, 0x4));
    route.noteNoisyAt(1000);
    check(!connected(true, false, 0x4));
    check(connected(false, true, 0x80));
    route.noteBluetooth(false);
    check(!connected(false, true, 0x80));
    route.noteBluetooth(true);
    check(connected(false, true, 0x80));
    check(!connected(false, true, 0x82));
    route.noteWired(false);
    route.noteWired(true);
    check(connected(true, false, 0x4));
    // Reverse handoff: a verified wired route takes over from Bluetooth.
    check(connected(false, true, 0x80));
    route.noteBluetooth(false);
    route.noteNoisyAt(2000);
    check(!connected(false, true, 0x80));
    check(connected(true, false, 0x4));
    // Unplug and reconnect while Android still reports the old wired mask.
    route.noteWired(false);
    route.noteNoisyAt(3000);
    check(!connected(true, false, 0x4));
    route.noteWired(true);
    check(connected(true, false, 0x4));
    route.noteBluetooth(true);
    // A late noisy broadcast after handoff can be cleared only on an
    // explicit, settled and independently confirmed Bluetooth-only route.
    check(connected(false, true, 0x80));
    route.noteNoisyAt(10000);
    check(!connected(false, true, 0x80));
    check(!route.clearNoisyBluetooth(11000, true, true, 0x80));
    check(!route.clearNoisyBluetooth(13000, false, true, 0x80));
    check(!route.clearNoisyBluetooth(13000, true, false, 0x80));
    check(!route.clearNoisyBluetooth(13000, true, true, 0x84));
    check(!route.clearNoisyBluetooth(13000, true, true, 0x82));
    check(route.clearNoisyBluetooth(13000, true, true, 0x80));
    check(connected(false, true, 0x80));
    route.noteBluetooth(false);
    route.noteNoisyAt(14000);
    check(!route.clearNoisyBluetooth(17000, true, true, 0x80));
    route.noteBluetooth(true);
    check(!connected(true, true, 0));
    for (int bit : new int[] {0x4, 0x8}) {
      check(connected(true, false, bit));
      check(!connected(false, true, bit));
      check(!connected(true, false, bit | 0x2));
    }
    for (int bit : new int[] {0x80, 0x100, 0x200}) {
      check(connected(false, true, bit));
      check(!connected(true, false, bit));
      check(!connected(false, true, bit | 0x2));
    }
    check(!connected(true, true, 0x4 | 0x40000000));
    MediaRoute missed = new MediaRoute();
    check(!missed.noteWired(false));
    missed.observe(false, false, 2);
    check(missed.observe(true, true, 4) == MediaRoute.Output.WIRED);
    check(missed.observe(true, true, 0x80) == MediaRoute.Output.BLUETOOTH);
    check(missed.noteWired(false));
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
          connected(mask == 4, mask == 0x80, mask));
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
