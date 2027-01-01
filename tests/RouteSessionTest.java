import app.mixtape.y1.*;
import java.util.*;

public final class RouteSessionTest extends ListeningSessionTest {
  static final String CAR = "bt:car";

  static void legacyMute() throws Exception {
    Output o = new Output();
    Properties saved = new Properties();
    saved.setProperty("volume", "0");
    Player p = new Player(catalog(), o, saved, 1);
    p.routes.startup("aux", 0);
    p.routes.choose("aux");
    check(p.volume == 0 && o.level == 0, "first output preserves a saved mute");
  }

  static void legacyLevels() throws Exception {
    Output o = new Output();
    Properties saved = new Properties();
    saved.setProperty("volume", "6");
    saved.setProperty("headphonePolicyVersion", "1");
    Player p = new Player(catalog(), o, saved, 1);
    p.routes.startup("aux", 0);
    p.routes.choose("aux");
    check(o.level == 6, "first cable inherits quiet level");
    p.holdMenu();
    p.center();
    p.wheel(1);
    p.center();
    p.wheel(10);
    p.center();
    p = new Player(catalog(), o, o.saved, 1);
    p.routes.startup("aux", 1);
    check(o.level == 16, "explicit cable level survives restart");
    p.routes.manual();
    p.routes.choose("aux:studio");
    check(o.level == 6, "named cable inherits original level after restart");
    p.routes.manual();
    p.routes.observe("bt:studio", 2);
    p.routes.choose("bt:studio");
    check(o.level == 6, "Bluetooth inherits original level");
    p.setLimit("speaker", 4);
    p.speakerEnabled = true;
    p.routes.manual();
    p.routes.observe("speaker", 3);
    p.routes.choose("speaker");
    check(o.level == 4, "speaker limit clamps inherited level");
  }

  static void checkDefaultLevel(Properties saved, String message) throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, saved, 1);
    p.routes.startup("aux", 0);
    p.routes.choose("aux");
    check(o.level == 30, message);
  }

  static void unaffectedLevels() throws Exception {
    Properties saved = new Properties();
    for (String value : Arrays.asList("30", "90", "-1", "invalid")) {
      saved.setProperty("volume", value);
      checkDefaultLevel(saved, "normal starting level for legacy volume " + value);
    }
    saved.setProperty("volume", "8");
    saved.setProperty("output", "");
    checkDefaultLevel(saved, "no selected output still marks a modern profile");
    saved.remove("output");
    saved.setProperty("volume.speaker", "8");
    checkDefaultLevel(saved, "per-output levels prevent migration even without a last output");
  }

  static void outputLimits() throws Exception {
    Output o = new Output();
    Player p = playing(o, CAR);
    p.setLimit(CAR, 20);
    check(p.customLimit(CAR) && p.maxVolume == 20 && o.level == 20 && p.recordingPlaying(),
        "lowering active Bluetooth limit clamps without stopping");
    p.setLimit("", 15);
    check(p.limit("bt:other") == 15 && p.maxVolume == 20 && o.level == 20,
        "default applies only to outputs without overrides");
    p.setLimit(CAR, 90);
    check(o.level == 20 && p.volume == 20, "raising limit leaves playback alone");
    p = new Player(catalog(), o, o.saved, 1);
    p.routes.startup(CAR, 1);
    check(p.maxVolume == 90 && p.limit("") == 15 && o.level == 20,
        "restore selected output with independent default");
    p.setLimit(CAR, -1);
    check(!p.customLimit(CAR) && p.maxVolume == 15 && o.level == 15, "restore default");
  }

  static void editDeviceLimit() throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, null, 1);
    p.routes.availability(false, Arrays.asList(new BluetoothMenu.Device("car", "Car", true, true)), 0);
    p.routes.startup(CAR, 0);
    p.routes.choose(CAR);
    p.holdMenu();
    p.wheel(2);
    p.center();
    p.center();
    p.wheel(3);
    check("Car".equals(p.settings.label(p.setting)) && "Default 75%".equals(p.settings.value(p.setting)),
        "remembered device shows inherited limit");
    p.center();
    p.center();
    p.wheel(-55);
    check(p.adjustingLimit() && p.maxVolume == 20 && o.level == 20, "edit active device limit");
    p.menu();
    p.menu();
    check("20%".equals(p.settings.value(p.setting)) && p.limit("") == 75,
        "back returns to the edited device without changing default");
    p.center();
    p.wheel(1);
    p.center();
    check("Default 75%".equals(p.settings.value(p.setting)) && p.maxVolume == 75 && o.level == 20,
        "Use default returns to same device without raising playback");
    p.center();
    p.center();
    p.routes.availability(false, Collections.<BluetoothMenu.Device>emptyList(), 1);
    check(!p.adjusting && p.settings.title().equals("Volume limits"),
        "unpair closes stale limit editor");
    p.wheel(-1);
    check(!p.customLimit(CAR), "a late wheel step cannot recreate a forgotten limit");
  }

  static void levels() throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, null, 1);
    p.routes.startup("aux", 0);
    p.routes.choose("aux");
    check(p.volume == 30 && o.level == 30, "generic AUX starts quietly");
    p.holdMenu();
    p.center();
    p.wheel(1);
    p.center();
    p.wheel(-10);
    p.center();
    p.routes.manual();
    p.routes.choose("aux:studio");
    check(p.volume == 30, "identified cable has its own level");
    p.center();
    p.wheel(5);
    p.center();
    p.routes.manual();
    p.routes.observe("bt:studio", 1);
    p.routes.choose("bt:studio");
    check(p.volume == 30, "same headphones on Bluetooth start quietly");
    p.center();
    p.wheel(-6);
    p.center();
    p = new Player(catalog(), o, o.saved, 1);
    p.routes.startup("bt:studio", 2);
    check(o.level == 24, "Bluetooth restored");
    p.routes.manual();
    p.routes.observe("aux", 3);
    p.routes.choose("aux:studio");
    check(o.level == 35, "identified wired level restored");
    p.routes.availability(true, Arrays.asList(new BluetoothMenu.Device("studio", "Studio", true, false)), 4);
    p.routes.availability(true, Collections.<BluetoothMenu.Device>emptyList(), 5);
    check(o.level == 20 && p.routes.selected().equals("aux"), "forget restores generic AUX level");
    p = new Player(catalog(), o, o.saved, 1);
    p.routes.startup("aux", 6);
    check(o.level == 20, "generic AUX restored");
  }

  static void sharedCableLimit() throws Exception {
    Output o = new Output();
    Player p = playing(o, CAR);
    p.routes.availability(false, Arrays.asList(new BluetoothMenu.Device("car", "Car", true, true)), 1);
    p.setLimit(CAR, 80);
    p.setLimit("aux", 10);
    p.setLimit("speaker", 25);
    check(o.level == 30 && p.maxVolume == 80, "inactive changes leave current output alone");
    p.routes.observe("aux", 2);
    check(p.maxVolume == 75, "no output no longer inherits previous device override");
    p.routes.choose("aux:car");
    check(p.maxVolume == 10 && o.level == 10, "identified AUX shares jack limit");
    p.routes.availability(true, Collections.<BluetoothMenu.Device>emptyList(), 3);
    check(!p.customLimit(CAR) && p.maxVolume == 10 && o.level == 10,
        "forgetting device clears its Bluetooth override and retains jack limit");
    p.routes.manual();
    p.routes.observe("speaker", 4);
    p.routes.choose("speaker");
    check(p.maxVolume == 25 && o.level == 25, "speaker override on switch");
    p.routes.manual();
    p.routes.skip();
    check(p.maxVolume == 75, "silent browsing uses default");
  }

  static void startup() throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, null, 1);
    p.speakerEnabled = true;
    p.routes.startup("speaker", 0);
    check(p.routes.visible() && !p.outputReady(), "permission must not select speaker");
    p.routes.observe(CAR, 1);
    p.routes.choose(CAR);
    check(CAR.equals(p.routes.selected()), "choose car");
    p = new Player(catalog(), o, o.saved, 1);
    p.routes.startup("aux", 2);
    check(p.routes.visible() && !p.outputReady(), "do not substitute AUX");
    p.routes.observe(CAR, 3);
    check(p.routes.visible() && !p.outputReady(), "late reply took over");
    p.routes.skip();
    p.routes.observe(CAR, 4);
    check(!p.routes.visible() && !p.outputReady(), "silent browsing");
    p = new Player(catalog(), o, o.saved, 1);
    p.routes.startup(CAR, 5);
    check(p.outputReady() && p.speaking && o.path.equals("voice/home0.mp3"), "restore exact route");
  }

  static Player playing(Output o, String key) throws Exception {
    Player p = new Player(catalog(), o, null, 1);
    p.spoken = false;
    p.speakerEnabled = true;
    p.routes.startup(key, 0);
    p.routes.choose(key);
    startShow(p, false);
    p.started(o.token);
    p.progress(2345, 10000);
    return p;
  }

  static void cableWhileBluetoothActive() throws Exception {
    Player p = playing(new Output(), CAR);
    List<BluetoothMenu.Device> devices = Arrays.asList(new BluetoothMenu.Device("car", "Car", true, true));
    p.routes.availability(true, devices, 1);
    check(p.paused && "aux".equals(p.selector.choice()) && "Cable · Connected".equals(p.selector.status()),
        "cable arrival while Bluetooth carries audio: " + p.selector.status());
    p.center();
    check("aux".equals(p.routes.pending()) && "Switching to cable".equals(p.selector.status()),
        "wait for the mixer to switch");
    p.routes.tick(10001);
    check("aux".equals(p.routes.failed()) && "Disconnect Bluetooth".equals(p.selector.status()),
        "explain why the attached cable is unavailable");
    p.center();
    p.routes.availability(false, devices, 10002);
    check("Plug in the cable".equals(p.selector.status()), "unplug while retrying");
    p.routes.availability(true, devices, 10003);
    p.routes.observe("aux", 10004);
    check(p.paused && "aux".equals(p.routes.selected()) && !p.selector.visible(),
        "cable ready after retry still requires play");
  }

  static void withdrawnArrivals() throws Exception {
    List<BluetoothMenu.Device> car = Arrays.asList(new BluetoothMenu.Device("car", "Car", true, true));
    for (boolean switched : new boolean[]{false, true}) {
      Output out = new Output();
      Player p = playing(out, CAR);
      p.routes.availability(true, car, 1);
      if (switched) p.routes.observe("aux", 2);
      check(p.paused && "aux".equals(p.selector.choice()), "confirm new cable");
      p.routes.availability(false, car, 3);
      p.routes.observe(CAR, 4);
      check(CAR.equals(p.selector.choice()) && !p.routes.reconnecting(),
          "unplug before confirmation returns to the previous choice");
      p.menu();
      check(!p.selector.visible() && p.paused && out.paused && p.positionMs == 2345,
          "dismissing the withdrawn cable must not resume playback");
    }

    Player p = playing(new Output(), "aux");
    p.routes.availability(true, car, 1);
    p.wheel(1);
    check(CAR.equals(p.selector.choice()), "highlight the Bluetooth arrival");
    p.routes.availability(true, Arrays.asList(new BluetoothMenu.Device("car", "Car", true, false)), 2);
    check(!p.selector.visible() && p.recordingPlaying() && "aux".equals(p.routes.selected()),
        "withdrawn Bluetooth offer leaves the current recording playing");
  }

  static void pauseDuringArrival() throws Exception {
    Player p = playing(new Output(), "aux");
    List<BluetoothMenu.Device> devices = Arrays.asList(new BluetoothMenu.Device("car", "Car", true, true));
    p.routes.availability(true, Collections.<BluetoothMenu.Device>emptyList(), 1);
    p.routes.availability(true, devices, 2);
    check(p.selector.visible(), "offer car while playing");
    p.accessory(Player.Command.PAUSE, 3);
    check(p.paused && !p.selector.visible(), "pause dismisses arrival immediately");
    p.accessory(Player.Command.PLAY, 4);
    p.routes.availability(true, devices, 5);
    check(!p.paused && !p.selector.visible(), "resume without a stale offer");
  }

  static void loss() throws Exception {
    for (int elapsed : new int[]{4999, 5000, 5001}) {
      Output o = new Output();
      Player p = playing(o, CAR);
      p.routes.observe("speaker", 100);
      check(p.paused && o.paused && p.routes.reconnecting(), "loss must pause even with speaker enabled");
      check("2345".equals(o.saved.getProperty("bookmark.s.position")), "preserve time");
      p.routes.observe(CAR, 100 + elapsed);
      p.routes.observe(CAR, 200 + elapsed);
      check(p.paused == (elapsed > 5000) && p.routes.visible() == p.paused, "deadline " + elapsed);
      check(p.positionMs == 2345 && o.starts == 1 && o.paused == p.paused, "reuse paused decoder");
    }
    Output o = new Output();
    Player p = playing(o, "aux");
    p.routes.observe("speaker", 100);
    check(p.paused && p.routes.visible() && !p.routes.reconnecting(), "unplug");
    p = playing(o, CAR);
    p.routes.observe("", 100);
    p.routes.observe("bt:different", 110);
    p.routes.observe(CAR, 120);
    check(p.paused && !p.outputReady(), "other device canceled automatic resume");
    p = playing(o, CAR);
    p.routes.observe("", 100);
    p.cancelAutomaticResume();
    p.routes.observe(CAR, 110);
    check(p.paused, "pause wins");
  }

  static class Radio implements Routes.Radio {
    String target;
    int requests;
    public void request(String key, boolean automatic) { target = key; requests++; }
    public void cancelRequest() { target = null; }
  }

  static void switchOutput() throws Exception {
    Output o = new Output();
    Player p = playing(o, CAR);
    Radio radio = new Radio();
    p.routes.bind(radio);
    p.menu();
    p.routes.wake(CAR, 10);
    check(p.screen == Player.PLAYBACK && !p.paused && o.starts == 1, "wake continues recording");
    p.routes.manual();
    check(p.paused && p.routes.visible(), "manual pause");
    p.routes.cancel();
    check(!p.paused && !p.routes.visible(), "cancel resumes original");
    p.routes.observe("", 20);
    check(CAR.equals(radio.target), "same device retry");
    p.routes.choose("bt:new");
    check("bt:new".equals(radio.target), "manual overrides immediately");
    p.routes.observe(CAR, 21);
    check(p.paused && "bt:new".equals(p.routes.pending()), "stale retry");
    p.routes.tick(10020);
    check(!p.routes.failed().isEmpty() && CAR.equals(p.routes.last()), "timeout retains choice");
    p.routes.retry();
    p.routes.observe("bt:new", 10030);
    check(p.paused && p.outputReady() && "bt:new".equals(p.routes.last()), "switch stays paused");
    p.accessory(Player.Command.PREVIOUS, 10031);
    p.accessory(Player.Command.NEXT, 10032);
    check(p.paused && p.positionMs == 2345 && o.starts == 1, "remote skips wait for Play");
    p.accessory(Player.Command.TOGGLE, 10033);
    check(!p.paused && !o.paused && p.positionMs == 2345, "toggle resumes switched recording");
    p.accessory(Player.Command.NEXT, 10034);
    check("p2".equals(o.path), "remote skip works again");
    p = new Player(catalog(), o, o.saved, 1);
    radio = new Radio();
    p.routes.bind(radio);
    p.routes.startup("aux", 0);
    p.routes.tick(30000);
    check(radio.requests == 1 && "bt:new".equals(radio.target), "startup once only");
    p.routes.wake("aux", 40000);
    p.routes.bluetoothOn();
    check(radio.requests == 3, "wake and Bluetooth activation");
    p.routes.choose("aux");
    int starts = o.starts;
    p.accessory(Player.Command.PREVIOUS, 40001);
    check(o.starts == starts, "switch before restoring the last recording waits for Play");
  }

  static void silentRequest() throws Exception {
    Output o = new Output();
    Player p = new Player(catalog(), o, null, 1, true);
    p.routes.startup("aux", 0);
    p.routes.skip();
    p.center();
    p.center();
    p.wheel(2);
    p.center();
    check(p.routes.requested() && !p.outputReady() && o.starts == 0, "open selector");
    p.routes.cancel();
    check(p.screen == Player.DETAIL && p.detailSelected == 2 && o.starts == 0 && p.active == null,
        "Menu returns to same highlight");
    p.center();
    p.routes.choose("aux");
    check(p.screen == Player.PLAYBACK && p.track == 1 && p.paused, "chosen track held");
    int starts = o.starts;
    p.skip(-1);
    p.skip(1);
    check(p.paused && p.track == 1 && o.starts == starts, "physical skip waits for Play");
    p.playPause();
    check("c2".equals(o.path) && !p.paused, "fresh Play");
    p.complete(o.token, true);
    p.started(o.token);
    p.progress(2500, 10000);
    p.routes.manual();
    p.routes.skip();
    for (Player.Command command : Player.Command.values()) {
      p.accessory(command, 50000);
      check(p.paused && p.track == 1 && p.positionMs == 2500, "silent remote " + command);
    }
    p.menu();
    p.wheel(-1);
    p.center();
    check(p.routes.requested(), "can still choose another recording");
    p.routes.choose("aux");
    check(p.paused && p.track == 0, "new choice waits for Play");
  }

  static void idleWake() throws Exception {
    Output o = new Output();
    Player p = playing(o, CAR);
    p.playPause();
    p.routes.observe("", 100);
    p.routes.wake(CAR, 200);
    check(p.paused && p.outputReady(), "idle wake restored last available");
    p.routes.wake("aux", 300);
    check(p.routes.visible() && !p.outputReady(), "wake unavailable");
    p.routes.skip();
    p.routes.wake(CAR, 400);
    check(!p.routes.visible() && !p.outputReady(), "honor explicit silent browsing");
  }

  static void wakeFromSettings() throws Exception {
    Output o = new Output();
    Player p = playing(o, CAR);
    p.menu();
    p.menu();
    p.holdMenu();
    p.center();
    p.wheel(3);
    p.center();
    check(p.diagnostics && p.paused, "sound check paused recording");
    p.accessory(Player.Command.PLAY, 10);
    p.routes.wake(CAR, 20);
    check(p.screen == Player.PLAYBACK && !p.diagnostics && !p.adjusting, "wake exits sound check");
    p.center();
    check(p.paused, "Center pauses after wake");
    p.menu();
    p.menu();
    p.holdMenu();
    p.center();
    p.wheel(1);
    p.center();
    p.wheel(-2);
    p.accessory(Player.Command.PLAY, 30);
    p.routes.wake(CAR, 40);
    check(!p.adjusting && p.screen == Player.PLAYBACK, "wake ends adjustment");
    check("28".equals(o.saved.getProperty("volume.bt:car")), "wake saves adjustment");
  }

  public static void main(String[] args) throws Exception {
    legacyMute();
    legacyLevels();
    unaffectedLevels();
    outputLimits();
    editDeviceLimit();
    sharedCableLimit();
    cableWhileBluetoothActive();
    withdrawnArrivals();
    pauseDuringArrival();
    wakeFromSettings();
    levels();
    startup();
    idleWake();
    silentRequest();
    switchOutput();
    loss();
  }
}
