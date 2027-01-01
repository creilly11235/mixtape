import app.mixtape.y1.*;
import java.io.*;
import java.util.*;

public class ListeningSessionTest {
  static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  static class Output implements Player.Output {
    String path, missing;
    int token, starts, level, position;
    boolean clip, paused;
    Properties saved;

    public void play(String p, boolean c, int pos, int t) {
      path = p;
      clip = c;
      position = pos;
      token = t;
      starts++;
      paused = false;
    }

    public void stop() {
      paused = true;
    }

    public void pause() {
      paused = true;
    }

    public void resume() {
      paused = false;
    }

    public void volume(int n) {
      level = n;
    }

    public boolean exists(String p) {
      return !p.equals(missing);
    }

    public void save(Properties p) {
      saved = new Properties();
      saved.putAll(p);
    }
  }

  static Library catalog() throws Exception {
    String s =
        "C\ts\tStory\ta\tnight\tc\nT\ts\ta\tOne\tp1\tc1\nT\ts\tb\tTwo\tp2\tc2\nT\ts\tc\tThree\tp3\tc3\n";
    return Library.read(new ByteArrayInputStream(s.getBytes("UTF-8")));
  }

  static void startShow(Player player, boolean detail) {
    player.center();
    player.center();
    if (detail) {
      check(player.screen == Player.DETAIL && player.detailSelected == 0, "show picker");
      player.center();
    }
    check(player.screen == Player.PLAYBACK, "play or resume show");
  }

  static void accessoryPlayback(boolean detail) throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.accessory(Player.Command.PLAY, 0);
    check(o.starts == 0 && p.screen == Player.HOME, "no last recording");
    startShow(p, detail);
    p.complete(o.token, true);
    p.progress(1200, 10000);
    while (p.screen != Player.HOME) p.menu();
    p.holdMenu();
    p.center();
    p.wheel(1);
    p.center();
    int starts = o.starts;
    p.accessory(Player.Command.PAUSE, 100);
    p.accessory(Player.Command.PAUSE, 200);
    check(p.paused && o.paused && p.positionMs == 1200, "accessory pause");
    check(o.starts == starts, "repeated pause or stop never starts playback");
    p.accessory(Player.Command.PLAY, 300);
    p.accessory(Player.Command.PLAY, 400);
    check(!p.paused && !o.paused && o.starts == 2, "resume just once");
    p.accessory(Player.Command.TOGGLE, 500);
    p.setHeadphonesConnected(false);
    p.accessory(Player.Command.TOGGLE, 600);
    p.accessory(Player.Command.PLAY, 700);
    p.setHeadphonesConnected(true);
    check(p.paused && o.paused, "no queued accessory play");
    p.accessory(Player.Command.TOGGLE, 800);
    check(!o.paused && p.adjustingVolume() && p.screen == Player.SETTINGS, "toggle leaves settings alone");
  }

  static void accessoryRestore(boolean detail) throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(o.token, true);
    p.started(o.token);
    p.progress(4212, 9000);
    p.checkpoint();
    p = new Player(catalog(), o, o.saved, 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.accessory(Player.Command.PLAY, 0);
    check("p1".equals(o.path) && o.position == 4212 && !o.paused, "resume after launch");
    check(p.screen == Player.SHELF && p.home == 1, "keep current shelf");
    o.saved.setProperty("recent.undiscovered", "99");
    p = new Player(catalog(), o, o.saved, 1, detail);
    p.setHeadphonesConnected(true);
    int starts = o.starts;
    p.accessory(Player.Command.PLAY, 1);
    check(o.starts == starts, "do not substitute an older recording before book discovery");
  }

  static void accessorySkip(boolean detail) throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.spoken = false;
    startShow(p, detail);
    while (p.screen != Player.HOME) p.menu();
    p.holdMenu();
    p.accessory(Player.Command.NEXT, 100);
    check("p2".equals(o.path) && p.setting == 0, "accessory next in settings");
    p.progress(4000, 10000);
    p.accessory(Player.Command.PREVIOUS, 200);
    check("p2".equals(o.path) && o.position == 0, "restart recording");
    p.accessory(Player.Command.PREVIOUS, 3201);
    check("p2".equals(o.path), "elapsed time even without decoder progress");
    p.accessory(Player.Command.PREVIOUS, 6200);
    check("p1".equals(o.path) && p.screen == Player.SETTINGS && p.setting == 0, "double previous");
  }

  static void journey(boolean detail) throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(o.token, true);
    check("p1".equals(o.path), "initial media");
    p.progress(1234, 10000);
    int volume = p.volume, level = o.level, initialStarts = o.starts;
    for (int tick : new int[] {1, 1, -1, 1}) {
      p.wheel(tick);
      check(
          p.track == 0
              && p.volume == volume
              && o.level == level
              && !p.paused
              && "p1".equals(o.path)
              && o.starts == initialStarts,
          "wheel tick changed playback");
    }
    p.skip(1);
    int stale = o.token;
    p.skip(1);
    int starts = o.starts;
    p.complete(stale, true);
    check(o.starts == starts && p.track == 2, "stale completion started media");
    p.setHeadphonesConnected(false);
    starts = o.starts;
    p.complete(o.token, true);
    check(p.paused && o.starts == starts, "route loss started media");
    p.setHeadphonesConnected(true);
    check(p.paused && o.starts == starts, "reconnect auto played");
    p.playPause();
    check(!p.paused && "p3".equals(o.path), "resume after loss");
    p.progress(2345, 10000);
    p.checkpoint();
    Player restored = new Player(catalog(), o, o.saved, 1, detail);
    restored.setHeadphonesConnected(true);
    startShow(restored, detail);
    check(restored.track == 2 && restored.positionMs == 2345, "bookmark restore");
  }

  static void settingsWhilePlaying(boolean detail) throws Exception {
    Properties state = new Properties();
    state.setProperty("headphonePolicyVersion", "1");
    state.setProperty("volume", "60");
    state.setProperty("maxVolume", "75");
    Output o = new Output();
    Player p = new Player(catalog(), o, state, 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(o.token, true);
    p.progress(1250, 10000);
    int token = o.token, starts = o.starts;
    p.menu();
    if (detail) p.menu();
    p.menu();
    p.holdMenu();
    check(p.screen == Player.SETTINGS && !p.paused, "settings while playing");
    p.center();
    p.wheel(1);
    p.center();
    p.wheel(-10);
    p.center();
    check(p.volume == 50 && o.level == 50, "current volume edit");
    p.menu();
    p.wheel(2);
    p.center();
    p.center();
    p.center();
    p.wheel(-40);
    p.center();
    check(p.maxVolume == 35 && p.volume == 35 && o.level == 35, "maximum clamps current volume");
    check(o.starts == starts && o.token == token, "settings interrupted playback");
    p.menu();
    p.menu();
    p.menu();
    p.playPause();
    check(p.screen == Player.PLAYBACK && !p.paused, "return to playback");
    p.checkpoint();
    Output restoredOut = new Output();
    Player restored = new Player(catalog(), restoredOut, o.saved, 1, detail);
    check(restored.volume == 35 && restored.maxVolume == 35, "settings persisted");
    restored.setHeadphonesConnected(true);
    startShow(restored, detail);
    check(restored.track == 0 && restored.positionMs == 1250, "settings journey bookmark");
  }

  static void overnight(boolean detail) throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(2);
    startShow(p, detail);
    p.complete(o.token, true);
    check("p1".equals(o.path), "night first story");
    int starts = o.starts;
    p.complete(o.token, true);
    check(p.paused && p.track == 1 && o.starts == starts, "night stops after story");
    p.checkpoint();
    Player morning = new Player(catalog(), o, o.saved, 1, detail);
    morning.setHeadphonesConnected(true);
    startShow(morning, detail);
    check(morning.track == 1 && morning.positionMs == 0, "morning resumes next story");
    check("c2".equals(o.path), "morning next title");
    morning.complete(o.token, true);
    check("p2".equals(o.path) && !o.clip, "morning next audio");
  }

  static void bedtimeFailure(boolean detail) throws Exception {
    Output out = new Output();
    Player p = new Player(catalog(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(2);
    startShow(p, detail);
    p.complete(out.token, true);
    check(!out.clip && "p1".equals(out.path), "bedtime recording selected");
    p.complete(out.token, false); // Decoder rejected the first file before starting.
    check(out.clip && "c2".equals(out.path), "bedtime fallback title missing");
    p.complete(out.token, true);
    check(!out.clip && "p2".equals(out.path), "bedtime fallback recording missing");
    p.started(out.token);
    p.progress(16324, 60000);
    p.batteryStatus(5, false);
    int starts = out.starts;
    p.complete(out.token, false);
    check(p.paused && !p.speaking && out.starts == starts, "failed bedtime story started audio");
  }

  static void resumeBedtime(boolean detail, boolean missing) throws Exception {
    Output out = new Output();
    Player p = new Player(catalog(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(2);
    startShow(p, detail);
    p.complete(out.token, true);
    p.started(out.token);
    p.progress(7210, 60000);
    p.playPause();
    p.menu();
    if (detail) p.menu();
    p.dwell();
    check(out.clip && "c".equals(out.path), "paused cover announcement");
    p.playPause();
    if (missing) out.missing = "p1";
    int starts = out.starts;
    p.playPause();
    if (!missing) {
      check(!out.clip && "p1".equals(out.path) && out.position == 7210, "resume night story");
      starts = out.starts;
      p.complete(out.token, false);
    }
    check(
        p.paused && out.starts == starts && p.track == 0 && p.positionMs == 7210,
        "failed bedtime resume advanced to another story, missing=" + missing);
  }

  static Library musicAndStories() throws Exception {
    String data =
        "C\ts\tStory\ta\tnight\tc\nT\ts\tx\tFirst\ts1\tt1\nT\ts\ty\tSecond\ts2\tt2\n"
            + "C\tmix\tAll\ta\tmix\tc\nC\tm\tAlbum\ta\talbum\tc\n"
            + "T\tm\ta\tOne\tp1\tc1\nT\tm\tb\tTwo\tp2\tc2\nT\tm\tc\tThree\tp3\tc3\n";
    return Library.read(new ByteArrayInputStream(data.getBytes("UTF-8")));
  }

  static void mixAliases() throws Exception {
    String data =
        "C\tall\tAll\tmix.jpg\tmix\t\n"
            + "C\ta\tFirst\ta.jpg\talbum\t\n"
            + "T\ta\tone\tOne\tMusic/σ.mp3\t\n"
            + "T\ta\ttwo\tTwo\tMusic/Café.mp3\t\n"
            + "C\tb\tSecond\tb.jpg\talbum\t\n"
            + "T\tb\talias\tOther\tMusic/ς.mp3\t\n"
            + "T\tb\tagain\tAgain\tMusic/CAFE\u0301.mp3\t\n"
            + "T\tb\tdot\tDot\tMusic/i.mp3\t\n"
            + "T\tb\tdotless\tDotless\tMusic/ı.mp3\t\n"
            + "C\tpick\tFavorites\tpick.jpg\tmix\t\n"
            + "T\tpick\talias\tFavorite\tMusic/ς.mp3\t\n"
            + "T\tpick\tone\tOriginal\tMusic/σ.mp3\t\n";
    Library lib = Library.read(new ByteArrayInputStream(data.getBytes("UTF-8")));
    List<Library.Track> all = lib.covers.get(0).tracks;
    check(all.size() == 4, "mix should merge aliases but keep dotted and dotless i distinct");
    check("one".equals(all.get(0).id) && "two".equals(all.get(1).id), "first album wins");
    check(lib.covers.get(2).tracks.size() == 4, "album lost aliases");
    List<Library.Track> pick = lib.covers.get(3).tracks;
    check(pick.size() == 2 && "Favorite".equals(pick.get(0).title), "explicit mix changed");
    check("b.jpg".equals(pick.get(0).albumArt), "explicit track lost its own album");
  }

  static void albumReturn(boolean detail) throws Exception {
    Output out = new Output();
    Player p = new Player(musicAndStories(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.wheel(1);
    p.center();
    if (detail) p.center();
    p.complete(out.token, true);
    check(!out.clip && "p1".equals(out.path), "album started");
    p.started(out.token);
    p.menu();
    if (detail) p.menu();
    p.menu();
    p.wheel(1);
    p.center();
    check(p.home == 2 && "s".equals(p.shelf.get(p.selected).id), "browsing Nighttime");
    p.playPause();
    p.menu();
    if (detail) {
      check(p.screen == Player.DETAIL && p.detailSelected == 1, "return to active song");
      p.menu();
    }
    check(p.screen == Player.SHELF && p.home == 1 && "m".equals(p.shelf.get(p.selected).id),
        "Music should show the active album after browsing Nighttime");
    p.menu();
    p.wheel(1);
    startShow(p, detail);
    p.complete(out.token, true);
    check(!out.clip && "s1".equals(out.path), "bedtime recording selected");
    p.started(out.token);
    int starts = out.starts;
    p.complete(out.token, true);
    check(p.paused && out.starts == starts, "return to Nighttime should stop after one story");
  }

  static void blockedTrack() throws Exception {
    Output out = new Output();
    Library library = musicAndStories();
    Player p = new Player(library, out, new Properties(), 1, true);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.wheel(1);
    p.center();
    p.center();
    p.complete(out.token, true);
    p.started(out.token);
    p.progress(16324, 60000);
    p.menu();
    p.setHeadphonesConnected(false);
    int starts = out.starts;
    p.wheel(1);
    p.center();
    check(p.paused && p.headphonesRequired && out.starts == starts, "blocked album choice");
    p.menu();
    check(p.screen == Player.SHELF && "m".equals(p.shelf.get(p.selected).id), "blocked Back");
    p.setHeadphonesConnected(true);
    p.checkpoint();
    check(p.paused && out.starts == starts, "reconnection started blocked choice");

    Output next = new Output();
    Player restored = new Player(library, next, out.saved, 1);
    check(restored.trackSelection, "saved setting should override default");
    restored.holdMenu();
    restored.wheel(2);
    restored.center();
    restored.wheel(3);
    restored.center();
    restored.menu();
    restored.menu();
    restored.setHeadphonesConnected(true);
    restored.wheel(1);
    restored.center();
    restored.center();
    restored.complete(next.token, true);
    check("p1".equals(next.path) && next.position == 16324,
        "blocked choice replaced album bookmark");

    p.playPause();
    p.playPause();
    p.complete(out.token, true);
    check(!out.clip && "p2".equals(out.path) && out.position == 0, "explicit play after reconnect");
    p.started(out.token);
    check("b".equals(out.saved.getProperty("bookmark.m.track")), "confirmed song saved");
  }

  static void restartShuffle(boolean detail, boolean browse) throws Exception {
    Output out = new Output();
    Player p = new Player(musicAndStories(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.center();
    Set<String> songs = new HashSet<String>();
    for (int i = 0; i < 3; i++) {
      if (i > 0) p.skip(1);
      p.complete(out.token, true);
      check(!out.clip && songs.add(out.path), "expected distinct shuffled songs");
      p.started(out.token);
    }
    p.progress(16324, 60000);
    if (browse) {
      p.playPause();
      p.menu();
      p.dwell();
      p.playPause();
    }
    int starts = out.starts;
    p.skip(1);
    check(p.paused && out.starts == starts, "Next at the end should stop the mix");
    if (browse) p.playPause();
    else {
      p.menu();
      p.center();
    }
    check(out.starts > starts && out.clip, "new cycle should start with a title");
    p.complete(out.token, true);
    check(!out.clip && songs.contains(out.path) && out.position == 0,
        "new mix inherited the previous song's position");
  }

  static void pausedBrowsing(boolean detail) throws Exception {
    Output out = new Output();
    Player p = new Player(catalog(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(out.token, true);
    p.started(out.token);
    p.progress(7210, 60000);
    int starts = out.starts;
    p.menu();
    if (detail) p.menu();
    p.dwell();
    check(out.starts == starts && !out.paused, "browsing interrupted playing media");
    p.playPause();
    p.playPause();
    p.menu();
    if (detail) p.menu();
    p.dwell();
    check(p.paused && out.clip && "c".equals(out.path), "paused shelf should speak the cover");
    int cover = out.token;
    p.menu();
    p.dwell();
    check(out.clip && "voice/home0.mp3".equals(out.path), "paused Home should name the choice");
    p.complete(cover, true);
    p.complete(out.token, true);
    starts = out.starts;
    p.playPause();
    check(p.paused && out.starts == starts, "returning from browsing should stay paused");
    p.playPause();
    check(!out.clip && "p1".equals(out.path) && out.position == 7210 && !p.paused,
        "resume directly at the paused position without repeating the title");
  }

  static void silentBookShelf(boolean detail) throws Exception {
    Output out = new Output();
    Library library = catalog();
    String book = "C\tbook\tBook\ta\tbook\ttitle.mp3\nT\tbook\tch1\tOne\tchapter.mp3\t\n";
    library.addBooks(Library.read(new ByteArrayInputStream(book.getBytes("UTF-8"))).covers);
    out.missing = "title.mp3";
    Player p = new Player(library, out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(out.token, true);
    p.started(out.token);
    p.progress(7210, 60000);
    p.playPause();
    p.menu();
    if (detail) p.menu();
    p.menu();
    p.wheel(-2);
    p.dwell();
    check(out.clip && "voice/home3.mp3".equals(out.path), "Audiobooks announcement");
    int starts = out.starts;
    p.center();
    p.dwell();
    check(out.paused && !p.speaking && out.starts == starts, "stale Home announcement");
    p.playPause();
    p.playPause();
    check(!out.clip && "p1".equals(out.path) && out.position == 7210, "paused story displaced");
  }

  static void delayedBookDiscovery(boolean detail) throws Exception {
    Properties saved = new Properties();
    saved.setProperty("recent.old", "35");
    Output out = new Output();
    Library library = catalog();
    Player p = new Player(library, out, saved, 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(out.token, true);
    p.started(out.token);
    String books =
        "C\told\tOld\ta\tbook\tc\nT\told\told1\tFirst\told.mp3\tfirst\n"
            + "C\tnew\tNew\ta\tbook\tc\nT\tnew\tnew1\tSecond\tnew.mp3\tsecond\n";
    library.addBooks(Library.read(new ByteArrayInputStream(books.getBytes("UTF-8"))).covers);
    p.menu();
    if (detail) p.menu();
    p.menu();
    p.wheel(-2);
    p.center();
    p.wheel(1);
    check("old".equals(p.shelf.get(0).id) && "new".equals(p.shelf.get(p.selected).id),
        "browsing should not reorder books");
    p.center();
    p.complete(out.token, true);
    check(!out.clip && "new.mp3".equals(out.path), "new book selected");
    p.started(out.token);
    p.menu();
    check("new".equals(p.shelf.get(0).id), "newly started book should outrank saved history");
    p.wheel(1);
    p.checkpoint();
    Player restored = new Player(library, new Output(), out.saved, 1, detail);
    restored.wheel(-2);
    restored.center();
    check("new".equals(restored.shelf.get(0).id), "restarted shelf should lead with latest book");
  }

  static void mixedUse(boolean detail, long seed) throws Exception {
    Random random = new Random(seed);
    Deque<String> trace = new ArrayDeque<String>();
    String[] names = {
      "wheel",
      "skip and late callback",
      "disconnect",
      "reconnect",
      "play/pause",
      "finish announcement",
      "settings volume"
    };
    Output out = new Output();
    Player player = new Player(catalog(), out, new Properties(), 1, detail);
    player.setHeadphonesConnected(true);
    startShow(player, detail);
    player.complete(out.token, true);
    boolean connected = true;
    try {
      for (int step = 0; step < 300; step++) {
        int action = random.nextInt(names.length);
        trace.addLast(step + ": " + names[action]);
        if (trace.size() > 30) trace.removeFirst();
        switch (action) {
          case 0:
            int track = player.track;
            player.wheel(random.nextBoolean() ? 1 : -1);
            check(player.track == track, "wheel changed track");
            break;
          case 1:
            int stale = out.token;
            player.skip(random.nextBoolean() ? 1 : -1);
            int starts = out.starts;
            if (stale != out.token) {
              player.complete(stale, true);
              check(out.starts == starts, "stale callback started audio");
            }
            break;
          case 2:
            connected = false;
            player.setHeadphonesConnected(false);
            check(player.paused, "disconnect did not pause");
            break;
          case 3:
            connected = true;
            int beforeReconnect = out.starts;
            player.setHeadphonesConnected(true);
            check(out.starts == beforeReconnect, "reconnect started audio");
            break;
          case 4:
            int beforePlay = out.starts;
            player.playPause();
            if (!connected) check(player.paused && out.starts == beforePlay, "play without route");
            break;
          case 5:
            if (player.speaking && !player.paused) player.complete(out.token, true);
            break;
          default:
            player.menu();
            if (player.screen == Player.DETAIL) player.menu();
            player.menu();
            player.holdMenu();
            player.center();
            player.wheel(random.nextBoolean() ? 1 : -1);
            player.center();
            player.menu();
            player.playPause();
        }
        check(
            player.volume >= 0 && player.volume <= player.maxVolume && player.maxVolume <= 100,
            "volume bounds");
        check(player.track >= 0 && player.track < 3, "track bounds");
      }
    } catch (AssertionError failure) {
      throw new AssertionError(
          "mixed-use seed="
              + seed
              + " detail="
              + detail
              + " recent actions="
              + trace
              + " failure="
              + failure.getMessage(),
          failure);
    }
  }

  static void albumJourney(boolean detail) throws Exception {
    String data =
        "C\tm\tAlbum\ta\talbum\tc\nT\tm\ta\tOne\tp1\tc1\nT\tm\tb\tTwo\tp2\tc2\nT\tm\tc\tThree\tp3\tc3\n";
    Library library = Library.read(new ByteArrayInputStream(data.getBytes("UTF-8")));
    Output out = new Output();
    Player p = new Player(library, out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.center();
    if (detail) {
      check(p.screen == Player.DETAIL, "album detail");
      p.wheel(2);
      p.center();
    }
    check(p.track == (detail ? 1 : 0), "album selection");
    p.complete(out.token, true);
    p.skip(1);
    int stale = out.token;
    p.skip(-1);
    int starts = out.starts;
    p.complete(stale, true);
    check(out.starts == starts, "album late completion");
    p.complete(out.token, true);
    p.progress(500, 5000);
    p.checkpoint();
    Player restored = new Player(library, out, out.saved, 1, detail);
    restored.setHeadphonesConnected(true);
    restored.wheel(1);
    restored.center();
    restored.center();
    if (detail) restored.center();
    check(restored.screen == Player.PLAYBACK, "album reentry");
  }

  static void queuedCompletion(
      boolean detail, boolean disconnect, boolean success, boolean reconnect) throws Exception {
    Output out = new Output();
    Player p = new Player(catalog(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(out.token, true);
    int queued = out.token;
    if (disconnect) {
      p.setHeadphonesConnected(false);
      if (reconnect) p.setHeadphonesConnected(true);
    } else p.playPause();
    int starts = out.starts;
    p.complete(queued, success);
    p.complete(queued, success);
    check(
        p.paused && out.starts == starts,
        "queued media completion auto played after " + (disconnect ? "reconnect" : "pause"));
    if (disconnect && !reconnect) {
      p.playPause();
      check(p.paused && out.starts == starts, "play without a route");
      p.setHeadphonesConnected(true);
      check(out.starts == starts, "route restored auto played");
    }
    p.playPause();
    check(
        !p.paused && out.starts > starts && "c2".equals(out.path),
        "explicit play starts next title");
    p.complete(out.token, true);
    check("p2".equals(out.path) && !out.clip, "explicit play starts next media");
  }

  static void completionBoundaries(boolean detail) throws Exception {
    Output out = new Output();
    Player p = new Player(catalog(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    startShow(p, detail);
    p.complete(out.token, true);
    p.complete(out.token, true);
    check(p.track == 1 && "c2".equals(out.path) && !p.paused, "normal completion advances");
    p.complete(out.token, true);
    check("p2".equals(out.path), "normal next media");
    p.skip(1);
    p.complete(out.token, true);
    p.playPause();
    int last = out.token, starts = out.starts;
    p.complete(last, true);
    check(p.paused && p.track == 2 && out.starts == starts, "paused end remains stopped");

    out = new Output();
    p = new Player(catalog(), out, new Properties(), 1, detail);
    p.setHeadphonesConnected(true);
    p.wheel(2);
    startShow(p, detail);
    p.complete(out.token, true);
    p.playPause();
    starts = out.starts;
    p.complete(out.token, true);
    check(
        p.paused && p.track == 1 && out.starts == starts,
        "paused bedtime advances without playing");
    p.playPause();
    check("c2".equals(out.path) && out.starts > starts, "bedtime play starts next title");
    p.complete(out.token, true);
    check("p2".equals(out.path), "bedtime play starts next media");
  }

  static void pausedShuffle(boolean detail) throws Exception {
    String data =
        "C\tmix\tAll\ta\tmix\tc\nC\tm\tAlbum\ta\talbum\tc\n"
            + "T\tm\ta\tOne\tp1\tc1\nT\tm\tb\tTwo\tp2\tc2\nT\tm\tc\tThree\tp3\tc3\n";
    Library library = Library.read(new ByteArrayInputStream(data.getBytes("UTF-8")));
    Output out = new Output();
    Player player = new Player(library, out, new Properties(), 9, detail);
    player.setHeadphonesConnected(true);
    player.wheel(1);
    player.center();
    player.center();
    player.complete(out.token, true);
    Set<Integer> heard = new HashSet<Integer>();
    List<Integer> order = new ArrayList<Integer>();
    for (int i = 0; i < 3; i++) {
      check(heard.add(player.track), "shuffle repeated a track within cycle");
      order.add(player.track);
      player.playPause();
      int starts = out.starts, finished = out.token;
      player.complete(finished, true);
      player.complete(finished, true);
      check(player.paused && out.starts == starts, "paused shuffle autoplayed");
      player.checkpoint();
      if (i == 1) {
        int next = player.track;
        Output restoredOut = new Output();
        Player restored = new Player(library, restoredOut, out.saved, 123456, detail);
        restored.setHeadphonesConnected(true);
        restored.wheel(1);
        restored.center();
        restored.center();
        check(restored.track == next, "restored shuffle current track");
        restored.complete(restoredOut.token, true);
        restored.skip(-1);
        check(restored.track == order.get(1), "restored shuffle previous track");
        restored.complete(restoredOut.token, true);
        restored.skip(1);
        check(restored.track == next, "restored shuffle next track");
      }
      if (i < 2) {
        check(!heard.contains(player.track), "shuffle did not advance");
        player.playPause();
        check(out.starts > starts, "shuffle did not resume");
        player.complete(out.token, true);
      } else {
        check(player.paused && out.starts == starts, "shuffle end did not stop");
      }
    }
  }

  static void deferredBatteryAfterDisconnect(boolean detail) throws Exception {
    Output out = new Output();
    Player player = new Player(catalog(), out, new Properties(), 1, detail);
    player.setHeadphonesConnected(true);
    startShow(player, detail);
    player.complete(out.token, true);
    player.batteryStatus(20, false);
    player.playPause();
    int finished = out.token, starts = out.starts;
    player.setHeadphonesConnected(false);
    player.complete(finished, true);
    check(player.paused && out.starts == starts, "battery boundary played without route");
    player.setHeadphonesConnected(true);
    check(out.starts == starts && player.paused, "battery boundary played on reconnect");
    player.playPause();
    check(
        "voice/battery20.mp3".equals(out.path) && out.starts > starts,
        "deferred battery warning missing");
    player.started(out.token);
    player.complete(out.token, true);
    check("c2".equals(out.path), "next title missing after battery warning");
    player.complete(out.token, true);
    check("p2".equals(out.path), "next media missing after battery warning");
  }

  public static void main(String[] args) throws Exception {
    mixAliases();
    for (boolean detail : new boolean[] {false, true}) {
      String profile = detail ? "album details" : "direct playback";
      System.out.println("Listening journeys: " + profile);
      accessoryPlayback(detail);
      accessoryRestore(detail);
      accessorySkip(detail);
      journey(detail);
      settingsWhilePlaying(detail);
      overnight(detail);
      delayedBookDiscovery(detail);
      pausedBrowsing(detail);
      silentBookShelf(detail);
      restartShuffle(detail, false);
      restartShuffle(detail, true);
      if (detail) blockedTrack();
      albumReturn(detail);
      bedtimeFailure(detail);
      resumeBedtime(detail, false);
      resumeBedtime(detail, true);
      albumJourney(detail);
      completionBoundaries(detail);
      pausedShuffle(detail);
      deferredBatteryAfterDisconnect(detail);
      for (boolean success : new boolean[] {false, true}) {
        queuedCompletion(detail, false, success, true);
        queuedCompletion(detail, true, success, true);
        queuedCompletion(detail, true, success, false);
      }
      for (long seed : new long[] {7348291L, 1L, 42L, 99991L}) {
        System.out.println("Mixed use: " + profile + ", seed=" + seed + ", steps=300");
        mixedUse(detail, seed);
      }
    }
    System.out.println("Listening session tests passed");
  }
}
