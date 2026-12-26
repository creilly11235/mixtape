import java.io.*;
import java.util.*;
import app.mixtape.y1.*;

/** Executable host checks; no Android runtime or audio device needed. */
public class PlayerTest {
  static class Out implements Player.Output {
    String path;
    boolean clip;
    int token, starts, stops, volume, pauses;
    Properties saved;
    Set<String> absent = new HashSet<String>();

    public void play(String p, boolean c, int pos, int t) {
      path = p;
      clip = c;
      token = t;
      starts++;
    }

    public void stop() {
      stops++;
    }

    public void pause() { pauses++; }

    public void resume() {}

    public void volume(int n) {
      volume = n;
    }

    public boolean exists(String p) {
      return !absent.contains(p);
    }

    public void save(Properties p) {
      saved = p;
    }
  }

  static void check(boolean b) {
    if (!b) throw new AssertionError();
  }

  static Library catalog() throws Exception {
    String c =
        "C\ts\tStory\ta\tnight\tc\nT\ts\ta\tOne\tp1\tc1\nT\ts\tb\tTwo\tp2\tc2\nT\ts\tc\tThree\tp4\tc4\nC\tmix\tAll\ta\tmix\tc\nC\tm\tAlbum\ta\talbum\tc\nT\tm\tx\tSong\tp3\tc3\nT\tm\ty\tSong2\tp5\tc5\nT\tm\tz\tSong3\tp6\tc6\n";
    return Library.read(new ByteArrayInputStream(c.getBytes("UTF-8")));
  }

  static void start(Player p, Out o) {
    p.center();
    p.center();
    if (p.trackSelection) p.center();
    check(o.clip);
    p.complete(o.token, true);
    check(!o.clip);
  }

  static void gateAndBookmark() throws Exception {
    Out o = new Out();
    Player p = new Player(catalog(), o, new Properties(), 1);
    p.setHeadphonesConnected(true);
    p.center();
    p.center();
    int old = o.token;
    p.skip(1);
    check(o.path.equals("c2"));
    p.complete(old, true);
    check(o.clip);
    p.complete(o.token, false);
    check(o.path.equals("p2"));
    p.progress(1234, 5000);
    p.playPause();
    check(p.paused);
    p.checkpoint();
    p = new Player(catalog(), o, o.saved, 1);
    p.setHeadphonesConnected(true);
    p.wheel(2);
    start(p, o);
    check(p.track == 1 && p.positionMs == 1234);
    p.complete(o.token, true);
    check(p.paused && p.track == 2 && p.positionMs == 0);
    p.checkpoint();
    p = new Player(catalog(), o, o.saved, 1);
    p.setHeadphonesConnected(true);
    start(p, o);
    check(p.track == 2 && p.positionMs == 0);
  }

  static void recovery() throws Exception {
    Out o = new Out();
    o.absent.add("p1");
    Player p = new Player(catalog(), o, new Properties(), 1);
    p.setHeadphonesConnected(true);
    p.center();
    p.center();
    check(o.path.equals("c2"));
    p.complete(o.token, true);
    check(o.path.equals("p2"));
    p.complete(o.token, false);
    check(o.path.equals("c4"));
    Properties saved = new Properties();
    saved.setProperty("bookmark.s.track", "removed");
    saved.setProperty("bookmark.s.index", "1");
    saved.setProperty("bookmark.s.position", "3000");
    p = new Player(catalog(), o, saved, 1);
    p.setHeadphonesConnected(true);
    p.center();
    p.center();
    check(p.track == 1 && p.positionMs == 0);
  }

  static void defaultLimit(Player p) {
    p.wheel(2);
    p.center(); // Parental controls
    p.center(); // Volume limits
    p.center(); // Default
    check(p.adjustingLimit());
  }

  static void navigationAndSettings() throws Exception {
    Out o = new Out();
    Player p = new Player(catalog(), o, new Properties(), 3);
    p.setHeadphonesConnected(true);
    p.holdMenu();
    check(p.screen == Player.SETTINGS);
    defaultLimit(p);
    p.wheel(-50);
    check(p.maxVolume == 25 && p.volume == 25);
    p.center();
    p.menu();
    p.menu();
    p.menu();
    check(p.screen == Player.HOME);
    start(p, o);
    int starts = o.starts;
    p.menu();
    p.dwell();
    check(o.starts == starts);
    p.menu();
    p.playPause();
    check(p.screen == Player.PLAYBACK);
    p.playPause();
    check(p.paused);
    p.playPause();
    check(!p.paused);
  }

  static void callbackAndNavigation() throws Exception {
    Out o = new Out();
    Player p = new Player(catalog(), o, new Properties(), 2);
    p.setHeadphonesConnected(true);
    p.wheel(-1);
    check(p.home == 4);
    p.wheel(1);
    check(p.home == 0);
    p.center();
    p.center();
    p.complete(o.token, true);
    int media = o.token;
    check(o.saved.getProperty("recent.s") == null);
    p.started(media + 1);
    check(o.saved.getProperty("recent.s") == null);
    p.started(media);
    check(o.saved.getProperty("recent.s") != null);
    int saves = o.saved.size();
    p.wheel(2);
    check(o.saved.size() == saves);
    p.progress(15001, 30000);
    check(o.saved.getProperty("bookmark.s.position").equals("15001"));
    p.menu();
    p.menu();
    p.wheel(1);
    p.center();
    p.playPause();
    check(p.screen == Player.PLAYBACK && p.home == 0);
    p = new Player(catalog(), o, new Properties(), 2);
    p.setHeadphonesConnected(true);
    p.center();
    p.center();
    int old = o.token;
    p.menu();
    p.complete(old, true);
    check(p.screen == Player.SHELF && !p.speaking);
  }

  static void shuffle() throws Exception {
    Out o = new Out();
    Player p = new Player(catalog(), o, new Properties(), 9);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    start(p, o);
    int a = p.track;
    p.skip(1);
    int b = p.track;
    check(a != b);
    p.complete(o.token, true);
    p.skip(1);
    int c = p.track;
    check(c != a && c != b);
    p.complete(o.token, true);
    p.skip(-1);
    check(p.track == b);
    p.checkpoint();
    p = new Player(catalog(), o, o.saved, 9);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.center();
    check(p.track == b);
    p.complete(o.token, true);
    p.skip(1);
    check(p.track == c);
  }

  static void regressions() throws Exception {
    Out o = new Out();
    Player p = new Player(catalog(), o, new Properties(), 1);
    p.setHeadphonesConnected(true);
    start(p, o);
    p.skip(1);
    p.complete(o.token, true);
    o.absent.add("p4");
    int stops = o.stops;
    p.skip(1);
    check(p.paused && o.stops > stops);
    o.absent.remove("p4");
    p.playPause();
    check(p.error == null);
    o = new Out();
    p = new Player(catalog(), o, new Properties(), 1);
    p.setHeadphonesConnected(true);
    start(p, o);
    p.menu();
    int media = o.token;
    p.complete(media, true);
    check(p.speaking);
    int title = o.token;
    stops = o.stops;
    p.menu();
    p.holdMenu();
    check(o.stops == stops);
    p.complete(title, true);
    check(!o.clip && o.path.equals("p2"));
    o = new Out();
    p = new Player(catalog(), o, new Properties(), 9);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    start(p, o);
    p.skip(1);
    p.complete(o.token, true);
    p.skip(1);
    p.complete(o.token, true);
    p.skip(1);
    check(p.paused);
    p.skip(-1);
    check(!p.paused);
    p.complete(o.token, true);
    p.checkpoint();
    Player restored = new Player(catalog(), o, o.saved, 9);
    restored.setHeadphonesConnected(true);
    restored.wheel(1);
    restored.center();
    restored.center();
    check(restored.track == p.track);
  }

  static void missingTailPreservesBookmark() throws Exception {
    Out o = new Out();
    Player p = new Player(catalog(), o, new Properties(), 1);
    p.setHeadphonesConnected(true);
    start(p, o);
    p.progress(777, 1000);
    o.absent.add("p2");
    o.absent.add("p4");
    p.skip(1);
    check(p.paused && p.track == 0 && p.positionMs == 777);
    p.checkpoint();
    check(o.saved.getProperty("bookmark.s.track").equals("a"));
    check(o.saved.getProperty("bookmark.s.position").equals("777"));
    o.absent.add("p1");
    p = new Player(catalog(), o, o.saved, 1);
    p.setHeadphonesConnected(true);
    p.center();
    p.center();
    p.checkpoint();
    check(o.saved.getProperty("bookmark.s.track").equals("a"));
    check(o.saved.getProperty("bookmark.s.position").equals("777"));
    o.absent.clear();
    p.menu();
    p.center();
    check(p.track == 0 && p.positionMs == 777);
    p.complete(o.token, true);
    p.skip(1);
    p.complete(o.token, true);
    p.skip(1);
    p.complete(o.token, true);
    o.absent.add("p2");
    p.skip(-1);
    check(p.track == 0);
  }

  static void emptyMixAndSnapshot() throws Exception {
    Library empty = Library.read(new ByteArrayInputStream("C\tmix\tAll\t\tmix\t\n".getBytes("UTF-8")));
    Out out = new Out();
    Player player = new Player(empty, out, new Properties(), 1);
    player.setHeadphonesConnected(true);
    player.wheel(1);
    player.center();
    player.center();
    check("No tracks".equals(player.error));
    player.checkpoint();
    Properties snapshot = out.saved;
    String old = snapshot.getProperty("volume");
    player.wheel(-1);
    player.checkpoint();
    check(old.equals(snapshot.getProperty("volume")));
  }

  static void bluetoothAndRouteLoss() throws Exception {
    for (boolean albumDetails : new boolean[] {false, true}) {
      Out out = new Out();
      Player p = new Player(catalog(), out, new Properties(), 1, albumDetails);
      p.setHeadphonesConnected(true);
      start(p, out);
      p.progress(4321, 10000);
      p.menu();if (p.screen == Player.DETAIL) p.menu();p.menu();p.holdMenu();
      p.wheel(1);p.center();
      check(p.screen == Player.BLUETOOTH && p.paused && out.pauses == 1);
      check("4321".equals(out.saved.getProperty("bookmark.s.position")));
      p.pauseForSafety();check(out.pauses == 1);
      p.menu();check(p.screen == Player.SETTINGS && p.setting == 1);
      p.wheel(2);p.center();
      p.wheel(1);p.center();check(p.screen == Player.HOME);
    }
    Out out = new Out();
    Player p = new Player(catalog(),out,new Properties(),1);
    p.setHeadphonesConnected(true);
    p.center();p.center();
    int announcement = out.token;
    p.pauseForSafety();
    check(p.paused && p.speaking && out.pauses == 1);
    p.complete(announcement,true);
    check(p.paused && out.clip);
    p.playPause();check(!p.paused && out.path.equals("p1"));
    p.progress(1234,10000);p.pauseForSafety();
    check(p.paused && "1234".equals(out.saved.getProperty("bookmark.s.position")));
    int pausedCount=out.pauses;p.pauseForSafety();check(out.pauses == pausedCount);
  }

  static void headphonePolicyAndMigration() throws Exception {
    for (boolean albumDetails : new boolean[] {false, true}) {
      Out out = new Out();
      Player p = new Player(catalog(), out, new Properties(), 1, albumDetails);
      check(!p.headphonesConnected && !p.speakerEnabled && p.maxVolume == 75);
      p.dwell();check(out.starts == 0);
      p.center();p.center();if (albumDetails) p.center();check(out.starts == 0 && p.paused && p.headphonesRequired);
      p.setHeadphonesConnected(true);check(p.paused && out.starts == 0);
      p.playPause();check(out.clip && out.path.equals("c1"));
      p.complete(out.token,true);check(!out.clip && out.path.equals("p1"));
      int starts = out.starts;
      p.setHeadphonesConnected(true);check(out.starts == starts && !p.paused);
      p.progress(1234, 10000);p.setHeadphonesConnected(false);
      check(p.paused && out.pauses == 1 && "1234".equals(out.saved.getProperty("bookmark.s.position")));
      p.setHeadphonesConnected(true);check(p.paused && out.starts == starts);
      p.playPause();check(!p.paused);

      Out voice = new Out();
      Player q = new Player(catalog(), voice, new Properties(), 1, albumDetails);
      q.setHeadphonesConnected(true);q.center();q.center();if (albumDetails) q.center();
      check(q.speaking && voice.clip);int stale=voice.token, priorStarts=voice.starts;
      q.setHeadphonesConnected(false);
      check(q.paused && !q.speaking);
      q.complete(stale, true);check(voice.starts == priorStarts);
      q.setHeadphonesConnected(true);check(q.paused && voice.starts == priorStarts);
      q.setHeadphonesConnected(false);check(q.paused && voice.starts == priorStarts);
      q.playPause();check(q.paused && voice.starts == priorStarts && q.headphonesRequired);
      q.setHeadphonesConnected(true);q.playPause();check(!q.paused && !voice.clip && "p1".equals(voice.path));
      int mediaStarts=voice.starts;q.setHeadphonesConnected(true);check(voice.starts == mediaStarts);
    }
    Properties old = new Properties();old.setProperty("maxVolume", "90");old.setProperty("volume", "88");
    Out out = new Out();Player p = new Player(catalog(),out,old,1);
    check(p.maxVolume==75 && p.volume==75 && "1".equals(out.saved.getProperty("headphonePolicyVersion")));
    p.holdMenu();defaultLimit(p);p.wheel(20);p.center();
    p.menu();p.wheel(2);p.center();check(!p.spoken && p.maxVolume==95);
    Player restored = new Player(catalog(),new Out(),out.saved,1);
    check(restored.maxVolume==95 && !restored.spoken);
    Properties lower = new Properties();lower.setProperty("maxVolume", "42");
    check(new Player(catalog(),new Out(),lower,1).maxVolume==42);
    lower.setProperty("maxVolume", "79");
    check(new Player(catalog(),new Out(),lower,1).maxVolume==79);
  }

  static void recencyCounter() throws Exception {
    Properties state = new Properties();
    state.setProperty("spoken", "false");
    state.setProperty("speakerEnabled", "true");
    state.setProperty("recent.s", "9");
    state.setProperty("recent.m", "50");
    Out out = new Out();
    Player p = new Player(catalog(), out, state, 1);
    p.center();p.center();p.started(out.token);
    check("51".equals(out.saved.getProperty("recent.s")));
    p.complete(out.token, true);p.started(out.token);
    check("52".equals(out.saved.getProperty("recent.s")));
    p.menu();p.menu();p.wheel(1);p.center();
    check(p.shelf.get(0).id.equals("m"));
    p.center();p.started(out.token);
    check("53".equals(out.saved.getProperty("recent.m")));

    state.setProperty("recent.s", Long.toString(Long.MAX_VALUE));
    state.setProperty("recent.m", "5");
    out = new Out();p = new Player(catalog(), out, state, 1);
    p.center();p.center();p.started(out.token);
    check(Long.toString(Long.MIN_VALUE).equals(out.saved.getProperty("recent.s")));
    p.complete(out.token, true);p.started(out.token);
    check("6".equals(out.saved.getProperty("recent.s")));
  }

  static void parentTransportControls() throws Exception {
    for (boolean albumDetails : new boolean[] {false, true}) {
      Out out = new Out();
      Player p = new Player(catalog(), out, new Properties(), 1, albumDetails);
      p.holdMenu();
      check(p.screen == Player.SETTINGS && p.setting == 0 && p.spoken);
      p.skip(1);check(p.setting == 1);
      p.playPause();check(p.screen == Player.BLUETOOTH);
      p.menu();check(p.screen == Player.SETTINGS && p.setting == 1);
      p.skip(1);check(p.setting == 2);
      p.playPause(); // Parental controls
      p.playPause(); // Volume limits
      p.playPause();check(p.adjustingLimit());
      int before = p.maxVolume;
      p.skip(-1);check(p.maxVolume == before - 1);
      p.playPause();check(!p.adjusting);
      p.menu();
      p.skip(1);check(p.focusedSetting() == Player.Choice.SPEAKER);
      p.playPause();check(p.speakerEnabled);
      p.skip(1);check(p.focusedSetting() == Player.Choice.SPOKEN);
      p.skip(1);check(p.focusedSetting() == Player.Choice.TRACK_SELECTION);
      check(p.trackSelection == albumDetails);
      p.playPause();check(p.trackSelection != albumDetails);
      p.menu();
      p.skip(1);check(p.focusedSetting() == Player.Choice.SYSTEM);
      p.playPause();
      p.skip(1);check(p.focusedSetting() == Player.Choice.DONE);
      p.skip(1);check(p.focusedSetting() == Player.Choice.DONE);
      p.playPause();check(p.screen == Player.HOME);
    }
  }

  static void batteryBoundaries() throws Exception {
    Out out = new Out();
    Properties settings = new Properties();settings.setProperty("spoken", "false");settings.setProperty("speakerEnabled", "true");
    Player p = new Player(catalog(),out,settings,1);
    p.center();p.center();check(!out.clip && out.path.equals("p1"));
    int media=out.token, starts=out.starts;
    p.batteryStatus(20,false);check(out.starts==starts);
    p.complete(media,true);check(out.clip && out.path.equals("voice/battery20.mp3"));
    // Repeated disconnected readings cannot cancel a speaker-allowed battery prompt.
    int warning=out.token, stops=out.stops;
    p.setHeadphonesConnected(false);check(out.stops==stops && p.speaking && !p.paused);
    check(!p.batteryWarningVisible);
    p.started(warning);check(p.batteryWarningVisible && p.batteryWarningLevel == 20);
    check("true".equals(out.saved.getProperty("battery.warned20")));
    p.dismissBatteryWarning();check(!p.batteryWarningVisible && p.speaking);
    p.complete(warning,true);check(!p.batteryWarningVisible && !out.clip && out.path.equals("p2"));
    p.skip(1);check(!out.clip && out.path.equals("p4"));
    p.batteryStatus(8,false);p.skip(-1);
    check(out.clip && out.path.equals("voice/battery10.mp3"));
    p.started(out.token);p.complete(out.token,true);check(out.path.equals("p2"));
    p.batteryStatus(5,false);p.skip(-1);
    check(out.path.equals("voice/battery5.mp3"));p.started(out.token);p.complete(out.token,true);
    p.skip(1);check(out.path.equals("voice/battery5.mp3"));
    p.started(out.token);p.complete(out.token,true);
    p.batteryStatus(30,true);p.skip(-1);check(!out.clip && out.path.equals("p1"));
    p.batteryStatus(20,false);p.skip(1);check(out.path.equals("voice/battery20.mp3"));
    int chargingStale=out.token;p.batteryStatus(20,true);
    check(!out.clip && out.path.equals("p2"));int afterCharging=out.starts;
    p.complete(chargingStale,true);check(out.starts==afterCharging);
    p.skip(-1);check(!out.clip && out.path.equals("p1"));

    // Lowest crossed threshold wins; loss of an actual headphone route stops the
    // pending alert and cannot start media until an explicit Play action.
    Out loss = new Out();Player q = new Player(catalog(),loss,settings,1);
    q.setHeadphonesConnected(true);q.center();q.center();q.batteryStatus(9,false);
    q.skip(1);check(loss.path.equals("voice/battery10.mp3"));
    int stale=loss.token, oldStarts=loss.starts;q.setHeadphonesConnected(false);
    check(q.paused && !q.speaking);q.complete(stale,true);check(loss.starts==oldStarts);
    q.setHeadphonesConnected(true);check(q.paused && loss.starts==oldStarts);
    q.playPause();check(loss.path.equals("voice/battery10.mp3"));
    q.started(loss.token);q.complete(loss.token,true);
    check(!q.paused && loss.path.equals("p2"));
  }

  static void bookShelf() throws Exception {
    String tsv="C\tb\tBook\t\tbook\t\nT\tb\t1\tChapter 1\tb1\t\nT\tb\t2\tChapter 2\tb2\t\nC\tc\tAnother Book\t\tbook\t\nT\tc\t3\tOnly Chapter\tc1\t\n";
    Library library=Library.read(new ByteArrayInputStream(tsv.getBytes("UTF-8")));
    for(boolean albumDetails:new boolean[]{false,true}) {
      Out out=new Out();Player p=new Player(library,out,new Properties(),1,albumDetails);
      p.setHeadphonesConnected(true);
      p.wheel(-2);check(p.home==3);p.center();check(p.shelf.size()==2);p.center();
      check(p.screen==Player.PLAYBACK && p.track==0 && out.path.equals("b1"));p.started(out.token);
      p.complete(out.token,true);check(p.track==1 && out.path.equals("b2"));
      p.progress(700,1000);p.checkpoint();
      Player restored=new Player(library,out,out.saved,1,albumDetails);restored.setHeadphonesConnected(true);restored.wheel(-2);restored.center();restored.center();
      check(restored.track==1 && restored.positionMs==700);
      restored.complete(out.token,true);check(restored.paused && restored.track==1 && restored.active.id.equals("b"));
      restored.menu();restored.wheel(1);restored.center();check(restored.active.id.equals("c"));
      restored.started(out.token);restored.complete(out.token,true);
      check(restored.paused && restored.active.id.equals("c"));
      restored.menu();check(restored.shelf.get(0).id.equals("c"));
    }
  }

  static void speakerAndUpdateSettings() throws Exception {
    for (boolean albumDetails : new boolean[]{false,true}) {
      Out out = new Out();Properties legacy=new Properties();legacy.setProperty("headphonePolicyVersion","1");
      Player p=new Player(catalog(),out,legacy,1,albumDetails);
      check(!p.speakerEnabled && !p.headphonesConnected);
      p.center();p.center();if (albumDetails) p.center();check(p.paused && p.headphonesRequired && out.starts==0);
      p.playPause();check(out.starts==0 && p.paused);
      p.menu();if (p.screen == Player.DETAIL) p.menu();p.menu();p.holdMenu();p.wheel(2);p.center();p.wheel(1);p.center();
      check(p.speakerEnabled && !p.headphonesRequired && "true".equals(out.saved.getProperty("speakerEnabled")));
      Player optedIn = new Player(catalog(),new Out(),out.saved,1,albumDetails);
      check(optedIn.speakerEnabled);
      p.menu();p.menu();p.playPause();check(p.screen==Player.PLAYBACK && out.starts==0);
      p.playPause();check(!p.paused && !out.clip && out.path.equals("p1"));
      p.menu();if (p.screen == Player.DETAIL) p.menu();p.menu();p.holdMenu();p.wheel(2);p.center();p.wheel(1);p.center();
      check(!p.speakerEnabled && p.paused && p.headphonesRequired);
      check("false".equals(out.saved.getProperty("speakerEnabled")));
      Player restored=new Player(catalog(),new Out(),out.saved,1,albumDetails);
      check(!restored.speakerEnabled);
      restored.holdMenu();restored.wheel(3);restored.center();restored.wheel(1);check(restored.setting==1);
      restored.setUpdateAvailable(true);check(restored.setting==2);
      restored.wheel(-1);restored.center();check(restored.consumeUpdateRequest());
      check(!restored.consumeUpdateRequest());
      restored.setUpdateAvailable(false);check(restored.setting==1);
      restored.center();check(restored.screen==Player.HOME);
    }
  }

  static void batteryRouteGate() throws Exception {
    Out out=new Out();Properties noSpeech=new Properties();noSpeech.setProperty("spoken","false");
    Player p=new Player(catalog(),out,noSpeech,1);
    p.batteryStatus(5,false);p.center();p.center();
    check(out.starts==0 && p.paused);
    p.setHeadphonesConnected(true);check(out.starts==0 && p.paused);
    p.playPause();check("p1".equals(out.path));
    p.skip(1);check("voice/battery5.mp3".equals(out.path));
    int stale=out.token, starts=out.starts;
    p.setHeadphonesConnected(false);p.complete(stale,true);
    check(p.paused && out.starts==starts);
    p.playPause();check(out.starts==starts);
    p.setHeadphonesConnected(true);check(out.starts==starts);
    p.playPause();check("voice/battery5.mp3".equals(out.path));
    p.started(out.token);p.complete(out.token,true);check("p2".equals(out.path));
  }

  static void blockedNavigation() throws Exception {
    for (boolean albumDetails : new boolean[] {false, true}) {
      Out out = new Out();
      Player p = new Player(catalog(), out, new Properties(), 1, albumDetails);
      p.wheel(1); p.center();
      // Select the album, not the All Songs mix.
      while (!p.shelf.get(p.selected).id.equals("m")) p.wheel(1);
      p.center();
      if (albumDetails) { check(p.screen == Player.DETAIL); p.center(); }
      check(p.screen == Player.PLAYBACK && p.headphonesRequired && p.paused);
      int track = p.track, volume = p.volume, position = p.positionMs;
      p.wheel(1); p.skip(1);
      check(p.track == track && p.volume == volume && p.positionMs == position);
      p.menu();
      check(p.screen == Player.SHELF && p.shelf.get(p.selected).id.equals("m"));
      check(p.track == track && p.positionMs == position);
      p.menu(); check(p.screen == Player.HOME);
      p.holdMenu(); check(p.screen == Player.SETTINGS);
    }
  }

  static void volumeEditingRegression() throws Exception {
    Properties state = new Properties();
    state.setProperty("headphonePolicyVersion", "1");
    state.setProperty("maxVolume", "75");
    state.setProperty("volume", "60");
    Out out = new Out();
    Player p = new Player(catalog(), out, state, 1);
    p.holdMenu();
    defaultLimit(p); p.wheel(10);
    check(p.maxVolume == 85 && p.volume == 60 && out.volume == 60);
    p.wheel(-40);
    check(p.maxVolume == 45 && p.volume == 45 && out.volume == 45);
    p.menu();
    check(!p.adjusting && "45".equals(out.saved.getProperty("maxVolume")) && "45".equals(out.saved.getProperty("volume")));
    p.menu(); p.menu(); p.wheel(-2); p.center(); p.wheel(1); p.center(); p.wheel(-5);
    check(p.volume == 40 && out.volume == 40);
    p.menu();
    check(!p.adjusting && "40".equals(out.saved.getProperty("volume")));
    Out restoredOut = new Out();
    Player restored = new Player(catalog(), restoredOut, out.saved, 1);
    check(restored.maxVolume == 45 && restored.volume == 40);
    restored.setHeadphonesConnected(true);
    start(restored, restoredOut);
    int track = restored.track, volume = restored.volume;
    boolean paused = restored.paused;
    restored.wheel(1); restored.wheel(-1);
    check(restored.track == track && restored.volume == volume && restored.paused == paused);
  }

  public static void main(String[] args) throws Exception {
    volumeEditingRegression();
    blockedNavigation();
    batteryRouteGate();
    speakerAndUpdateSettings();
    bookShelf();
    batteryBoundaries();
    parentTransportControls();
    recencyCounter();
    headphonePolicyAndMigration();
    bluetoothAndRouteLoss();
    emptyMixAndSnapshot();
    gateAndBookmark();
    recovery();
    navigationAndSettings();
    callbackAndNavigation();
    shuffle();
    regressions();
    missingTailPreservesBookmark();
    if (args.length > 0) {
      FileInputStream f = new FileInputStream(args[0]);
      try {
        check(!Library.read(f).covers.isEmpty());
      } finally {
        f.close();
      }
    }
    System.out.println("Player tests passed");
  }
}
