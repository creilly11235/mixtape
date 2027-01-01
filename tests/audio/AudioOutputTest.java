package app.mixtape.y1;

import android.content.Context;
import android.media.MediaPlayer;
import java.io.*;
import java.util.Properties;

/** Real player, decoder callbacks and route policy with a host-side Android mixer. */
public class AudioOutputTest {
  private static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  private final Context context = new Context();
  private final AudioOutput output = new AudioOutput(context, new File("."));
  private final Player player;

  private AudioOutputTest(boolean speaker, int mask, int index) throws Exception {
    this(mask, index, preferences(speaker));
  }

  private static Properties preferences(boolean speaker) {
    Properties settings = new Properties();
    settings.setProperty("volume", "100");
    settings.setProperty("maxVolume", "100");
    settings.setProperty("headphonePolicyVersion", "1");
    settings.setProperty("speakerEnabled", Boolean.toString(speaker));
    settings.setProperty("spoken", "false");
    return settings;
  }

  private AudioOutputTest(int mask, int index, Properties settings) throws Exception {
    context.music.index = index;
    context.music.mask = mask;
    if (settings == null) settings = AudioOutput.load(context);
    Library library = Library.read(new ByteArrayInputStream(
        "C\ts\tStory\ta\tnight\tc\nT\ts\ta\tOne\tp1\tc1\n".getBytes("UTF-8")));
    new File("p1").createNewFile();
    player = new Player(library, output, settings, 1, Boolean.getBoolean("picker"));
    output.bind(player);
    player.setHeadphonesConnected(HeadphoneRoute.connected(context));
  }

  private MediaPlayer play() {
    player.center();
    player.center();
    if (player.screen == Player.DETAIL) player.center();
    MediaPlayer m = MediaPlayer.current;
    m.prepared.onPrepared(m);
    check(m.playing && context.music.writes == 0, "restoring playback changed the stream");
    return m;
  }

  private void openVolume() {
    player.menu();
    if (player.screen == Player.DETAIL) player.menu();
    player.menu();
    player.holdMenu();
    player.center();
    player.wheel(1);
    player.center();
    check(player.screen == Player.SETTINGS && player.adjusting, "Volume control unavailable");
  }

  private void volumeWheel() {
    MediaPlayer m = play();
    openVolume();
    check("Volume".equals(player.focusedSetting().label)
        && "90%".equals(player.focusedSetting().value(player))
        && player.focusedSetting().level(player) == 90, "inherited media level hidden");
    player.wheel(10);
    check(player.listeningVolume() == 100 && context.music.index == 10 && m.left == 1 && m.right == 1,
        "Volume " + player.volume + "% left Android at " + context.music.index + "/10");
    player.wheel(-50);
    check(context.music.index == 5 && m.left == 1 && m.right == 1, "50% applied twice");
    player.wheel(-50);
    check(context.music.index == 0 && m.left == 0 && m.right == 0, "mute");
    check("Volume 0%".equals(player.muteReason()), "app mute misidentified");
    output.release();
  }

  private void wakeWithVolumeOpen() {
    player.routes.startup("aux", 0);
    player.routes.choose("aux");
    player.holdMenu();
    player.center();
    player.wheel(1);
    player.center();
    check(player.adjustingVolume(), "Volume control unavailable");
    context.music.mask = 2;
    player.routes.observe("", 1);
    context.music.mask = 8;
    player.routes.wake("aux", 2);
    check("aux".equals(player.routes.selected()) && player.volume > 0, "AUX not restored");
    check(context.music.writes == 0 && context.music.index == 0, "AUX wake unmuted Android");
    output.release();
  }

  private void staleVolume(String selected, String detected, int newMask) {
    String[] bluetooth = {detected};
    output.identity = () -> bluetooth[0];
    context.music.max = 15;
    player.routes.startup(detected, 0);
    player.routes.choose(selected);
    MediaPlayer m = play();
    openVolume();
    check(player.adjustingVolume() && player.outputReady() && player.volume == 30
        && "Device muted".equals(player.muteReason()), "muted route not selected");

    // The mixer changes before the activity gets the route callback.
    int original = context.music.mask;
    Runnable restore = () -> {
      context.music.mask = original;
      context.music.index = 0;
      bluetooth[0] = detected;
    };
    context.music.mask = newMask;
    context.music.index = 11;
    bluetooth[0] = "bt:other";
    output.tick();
    check(m.left == 0 && m.right == 0, "stale route received decoder gain");
    player.wheel(1);
    player.checkpoint();
    check(player.volume == 30 && "30".equals(AudioOutput.load(context).getProperty("volume." + selected)),
        "stale edit changed saved " + selected + " level to " + player.volume);
    check(context.music.writes == 0 && context.music.index == 11
        && "0/15".equals(player.systemLevel()) && "Device muted".equals(player.muteReason()),
        "incoming route supplied the selected device's volume");

    // The wrong output can disappear again between sampling and validation.
    context.music.onRead = restore;
    output.refreshVolume();
    check("Device muted".equals(player.muteReason()) && m.left == 0,
        "accepted the other output's sample when the selected route returned");
    context.music.onRead = null;
    restore.run();
    output.refreshVolume();
    context.music.onRead = () -> {
      context.music.mask = newMask;
      context.music.index = 11;
      bluetooth[0] = "bt:other";
    };
    player.wheel(1);
    check(player.volume == 30 && context.music.writes == 0 && "Device muted".equals(player.muteReason()),
        "output switched while reading the shared mixer");

    context.music.onRead = null;
    restore.run();
    output.refreshVolume();
    player.wheel(1);
    check(player.volume == 1 && context.music.writes == 1 && context.music.index == 1
        && player.muteReason() == null && Math.abs(m.left - .15f) < .001f,
        "first stable edit failed for " + selected);
    output.release();
  }

  private void staleReadback(boolean switchedBeforeRead) {
    player.routes.startup("speaker", 0);
    player.routes.choose("speaker");
    openVolume();
    Runnable switchToAux = () -> {
      context.music.mask = 8;
      context.music.index = 8;
    };
    if (switchedBeforeRead) {
      context.music.onWrite = () -> {
        switchToAux.run();
        context.music.onRead = () -> context.music.mask = 2;
      };
    } else context.music.onRead = () -> context.music.onRead = switchToAux;
    player.wheel(1);
    check(context.music.writes == 1 && player.volume == 30 && "Device muted".equals(player.muteReason()),
        "readback used another device's level");
    output.release();
  }

  private void silentSpeaker() {
    MediaPlayer m = play();
    m.position = 3200;
    output.tick();
    check(player.screen == Player.PLAYBACK && player.speakerEnabled && !player.paused
        && player.positionMs == 3200 && !player.headphonesRequired, "silent playback stalled");
    check(player.listeningVolume() == 0 && player.volume == 100, "mute changed saved level");
    check("Device muted".equals(player.muteReason()), "silent speaker has no explanation");
    m.position = 5200;
    output.tick();
    check(player.positionMs == 5200 && context.music.index == 0 && context.music.writes == 0
        && "Device muted".equals(player.muteReason()), "mute cleared on its own");
    openVolume();
    player.wheel(1);
    check(player.volume == 1 && context.music.index == 1 && Math.abs(m.left - .1f) < .001f,
        "first step from system mute jumped to " + player.volume + "%");
    check(player.muteReason() == null && m.playing, "stale mute after adjustment");
    context.music.index = 0;
    m.position = 7200;
    output.tick();
    check("Device muted".equals(player.muteReason()) && context.music.index == 0
        && player.positionMs == 7200, "external mute overridden or missed");
    context.music.max = 255;
    context.music.index = 1;
    m.position = 8200;
    output.tick();
    check(player.muteReason() == null, "nonzero media step misreported as mute");
    output.release();
  }

  private AudioOutputTest restartOnSpeaker() throws Exception {
    player.checkpoint();
    output.release();
    return new AudioOutputTest(2, 0, null);
  }

  private void bluetoothBetweenRestarts() throws Exception {
    MediaPlayer first = play();
    first.position = 3400;
    output.tick();
    AudioOutputTest next = restartOnSpeaker();
    MediaPlayer m = next.play();
    check(m.position == 3400 && next.player.speakerEnabled
        && "Device muted".equals(next.player.muteReason()), "first restart lost speaker state");

    next.context.music.mask = 128;
    next.context.music.index = 6;
    next.player.setHeadphonesConnected(HeadphoneRoute.connected(next.context));
    m.position = 5100;
    next.output.tick();
    check(m.playing && next.player.listeningVolume() == 60 && next.player.muteReason() == null
        && m.left == 1 && m.right == 1, "speaker mute followed playback to Bluetooth");

    m.position = 9200; // Bluetooth drops between screen-off progress polls.
    next.context.music.mask = 2;
    next.context.music.index = 0;
    next.player.setHeadphonesConnected(HeadphoneRoute.connected(next.context));
    check(next.player.paused && !m.playing, "Bluetooth loss auto-played on speaker");
    check(next.player.positionMs == 9200, "Bluetooth loss saved the previous poll");
    next.player.playPause();
    check(m.playing && "Device muted".equals(next.player.muteReason())
        && next.context.music.writes == 0, "Bluetooth level copied onto speaker");
    AudioOutputTest last = next.restartOnSpeaker();
    MediaPlayer restored = last.play();
    check(restored.position == 9200 && last.player.volume == 100
        && "Device muted".equals(last.player.muteReason()), "second restart hid speaker mute");
    last.openVolume();
    last.player.wheel(1);
    check(last.context.music.index == 1 && last.player.muteReason() == null,
        "speaker volume could not recover after switching outputs");
    last.output.release();
  }

  private void speakerOff() {
    player.center();
    player.center();
    if (player.screen == Player.DETAIL) player.center();
    check(player.headphonesRequired && player.paused, "speaker privacy lost");
    openVolume();
    player.wheel(-10);
    check(context.music.writes == 0 && player.volume == 90,
        "inactive speaker stream interfered with preferences");
    output.release();
  }

  private void sample() {
    player.routes.startup("aux", 0);
    player.routes.choose("aux");
    player.holdMenu();
    player.center();
    player.wheel(3);
    player.center();
    check("3/10".equals(player.systemLevel()) && "No".equals(player.muteState()), "system diagnostics");
    context.music.max = 0;
    output.tick();
    check("Unknown".equals(player.systemLevel()) && "Unknown".equals(player.muteState()),
        "unavailable mixer should not claim unmuted");
    context.music.max = 10;
    output.tick();
    player.center();
    MediaPlayer sample = MediaPlayer.current;
    sample.prepared.onPrepared(sample);
    check(sample.playing && sample.left <= .2f && context.music.writes == 0,
        "sound check must be quiet with no system volume changes");
    android.os.Handler.main.advance(1000, time -> {});
    check(!sample.playing && !player.speaking, "sample continued past one second");
    output.release();
  }

  private void outputLimit(boolean changingRoute) {
    player.routes.startup("aux", 0);
    player.routes.choose("aux");
    MediaPlayer m = play();
    if (changingRoute) context.music.mask = 2;
    player.setLimit("aux", 20);
    float expected = changingRoute ? 0 : .2f;
    check(m.left == expected && m.right == expected, "jack limit did not clamp playback");
    context.music.mask = 8;
    player.setLimit("aux", 90);
    output.tick();
    check(m.left == .2f && m.right == .2f && context.music.writes == 0,
        "raising a limit boosted decoder gain on a quiet mixer");
    output.release();
  }

  private static AudioOutputTest wired(Properties settings) throws Exception {
    AudioOutputTest t = new AudioOutputTest(8, 11, settings);
    t.context.music.max = 15;
    t.player.routes.startup("aux", 0);
    return t;
  }

  private static void pairAgain() throws Exception {
    Properties settings = preferences(false);
    settings.setProperty("output", "aux");
    settings.setProperty("gainCeiling.aux", "45");
    settings.setProperty("maxVolume.aux", "70");
    AudioOutputTest t = wired(settings);
    Player p = t.player;
    BluetoothMenu.Device device = new BluetoothMenu.Device("studio", "Studio", true, false);
    p.routes.availability(true, java.util.Collections.singletonList(device), 1);
    p.routes.manual();
    p.routes.observe("bt:studio", 2);
    p.routes.choose("bt:studio");
    p.setLimit("bt:studio", 35);
    p.setLimit("bt:studio", 90);
    p.routes.manual();
    p.routes.observe("aux", 3);
    p.routes.choose("aux:studio");
    p.setLimit("aux", 40);
    p.setLimit("aux", 70);
    p.routes.availability(true, java.util.Collections.<BluetoothMenu.Device>emptyList(), 4);
    check(p.routes.selected().equals("aux") && p.gainCeiling == 45, "generic AUX hold lost");
    p.routes.availability(true, java.util.Collections.singletonList(device), 5);
    p.routes.manual();
    p.routes.choose("aux:studio");
    check(p.gainCeiling == 70, "paired again with stale wired gain");
    p.routes.manual();
    p.routes.observe("bt:studio", 6);
    p.routes.choose("bt:studio");
    check(p.gainCeiling == 100, "paired again with stale Bluetooth gain");
    t.output.release();
  }

  private static void savedLimit(boolean restart) throws Exception {
    Properties settings = preferences(false);
    settings.setProperty("output", "aux");
    settings.setProperty("maxVolume", "75");
    settings.setProperty("volume.aux", "65");
    settings.setProperty("volume.aux:headphones", "55");
    AudioOutputTest t = wired(settings);
    MediaPlayer m = t.play();
    check(m.left == .75f, "legacy level lost");
    t.player.setLimit("", 50);
    check(m.left == .5f, "default limit failed to clamp");
    t.player.setLimit("aux", 35);
    t.player.setLimit("aux", 60);
    check(m.left == .35f && m.playing && t.context.music.writes == 0, "limit edit boosted gain");
    if (restart) {
      t.output.release();
      t = wired(null);
      m = t.play();
    } else {
      t.player.routes.manual();
      t.player.routes.choose("aux:headphones");
      check(t.player.volume == 55 && t.player.maxVolume == 60 && m.left == .6f,
          "wired profiles should share only the parental limit");
      t.player.routes.manual();
      t.player.routes.choose("aux");
    }
    check(t.player.volume == 35 && t.player.maxVolume == 60 && m.left == .35f && m.right == .35f
        && t.context.music.writes == 0, "restored gain " + m.left + ", restart=" + restart);
    t.player.setLimit("aux", -1);
    t.player.setLimit("", 80);
    check(m.left == .35f && t.player.maxVolume == 80, "default boosted gain");
    t.openVolume();
    t.context.music.mask = 2;
    t.player.wheel(1);
    t.context.music.mask = 8;
    t.output.refreshVolume();
    check(t.player.volume == 35 && m.left == .35f && t.context.music.writes == 0,
        "rejected edit released gain ceiling");
    t.player.wheel(1);
    check(t.player.volume == 36 && m.left == .8f, "accepted edit did not release ceiling");
    t.player.setLimit("", 0);
    t.player.setLimit("", 75);
    check(t.player.volume == 0 && m.left == 0, "raising limit unmuted playback");
    t.player.wheel(1);
    check(t.player.volume == 1 && m.left > 0, "could not recover from a zero limit");
    t.output.release();
  }

  private void openDefaultFromVolume() {
    player.center();
    player.menu();
    player.wheel(2);
    player.center();
    player.center();
    player.center();
    check(player.adjustingLimit(), "Default limit editor unavailable");
  }

  private void externalJump() {
    MediaPlayer m = play();
    output.setVisible(false);
    openVolume();
    openDefaultFromVolume();
    player.wheel(-60);
    context.music.index = 10;
    check(m.playing && m.left <= .4f && m.right <= .4f, "gain above limit before poll");
    output.tick();
    check(context.music.writes == 0 && player.listeningVolume() == 40,
        "external change did not preserve limit and shared stream");
    output.release();
  }

  private void limit() {
    context.music.max = 15;
    MediaPlayer m = play();
    openVolume();
    openDefaultFromVolume();
    player.wheel(-65);
    check(player.listeningVolume() == 35 && m.left == .35f && m.right == .35f,
        "lower limit failed to attenuate live output");
    player.wheel(5);
    check(context.music.writes == 0 && player.volume == 35, "limit change raised volume");
    check("Volume limit".equals(player.focusedSetting().label)
        && "40%".equals(player.focusedSetting().value(player))
        && player.focusedSetting().level(player) == 40, "limit bar follows listening volume");
    player.center();
    player.menu();
    player.menu();
    player.wheel(-2);
    player.center();
    player.wheel(1);
    player.center();
    player.wheel(80);
    check(context.music.index == 6 && player.listeningVolume() == 40 && m.left == .4f,
        "volume exceeded the limit or applied it twice");
    player.wheel(-5);
    check(context.music.index == 6 && m.left == .4f && player.listeningVolume() == 35,
        "coarse system steps must not bypass decoder ceiling");
    openDefaultFromVolume();
    player.wheel(-40);
    check("Limit 0%".equals(player.muteReason()), "zero limit misidentified");
    output.release();
  }

  private void restrictedStream(boolean denied) {
    MediaPlayer m = play();
    openVolume();
    context.music.locked = true;
    context.music.denied = denied;
    player.wheel(20);
    check(m.playing && context.music.index == 3 && player.listeningVolume() == 30,
        "restricted stream displayed an unaccepted level " + player.listeningVolume());
    context.music.denied = false;
    context.music.unavailable = true;
    player.wheel(-30);
    check(m.left == 0 && m.right == 0, "restricted stream cannot mute");
    output.release();
  }

  private void switchDuringPrepare() {
    player.routes.startup("aux", 0);
    player.routes.choose("aux");
    player.center();
    player.center();
    if (player.screen == Player.DETAIL) player.center();
    MediaPlayer m = MediaPlayer.current;
    context.music.mask = 2;
    m.prepared.onPrepared(m);
    check(!m.playing && player.paused && !player.outputReady(), "prepared media leaked to speaker");
    output.release();
  }

  private void switchDuringGain(String route, int nextMask) {
    String[] peer = {route};
    output.identity = () -> peer[0];
    player.routes.startup(route, 0);
    player.routes.choose(route);
    player.center();
    player.center();
    if (player.screen == Player.DETAIL) player.center();
    MediaPlayer m = MediaPlayer.current;
    int original = context.music.mask;
    m.onVolume = () -> {
      m.onVolume = null;
      context.music.mask = nextMask;
      peer[0] = "bt:other";
    };
    m.prepared.onPrepared(m);
    check(m.starts == 0,
        "started on a replacement output during gain setup for " + route);
    check(player.paused && !player.outputReady() && m.left == 0 && m.right == 0,
        "route loss did not pause and silence the prepared decoder");
    check(context.music.writes == 0 && "30".equals(AudioOutput.load(context).getProperty("volume." + route)),
        "route change altered the mixer or saved volume");

    context.music.mask = original;
    peer[0] = route;
    player.routes.observe(route, android.os.SystemClock.elapsedRealtime() + 1);
    player.routes.manual();
    player.routes.choose(route);
    check(player.paused && m.starts == 0, "route return started unplayed media");
    player.playPause();
    check(m.playing && m.starts == 1 && m.left > 0 && m.right > 0 && context.music.writes == 0,
        "explicit Play failed after restoring " + route);
    output.release();
  }

  private void focusLoss() {
    MediaPlayer m = play();
    check(context.music.focus != null, "no audio focus requested");
    m.position = 5400;
    context.music.focus.onAudioFocusChange(-2);
    check(!m.playing && player.paused && player.positionMs == 5400, "focus loss left audio playing");
    context.music.focus.onAudioFocusChange(1);
    check(!m.playing && player.paused, "gain auto-resumed");
    context.music.denyFocus = true;
    player.playPause();
    check(!m.playing && player.paused, "played despite focus denial");
    context.music.denyFocus = false;
    player.playPause();
    check(m.playing && !player.paused, "fresh play after focus recovery");
    output.release();
    check(context.music.focus == null, "focus retained after exit");
  }

  public static void main(String[] args) throws Exception {
    new AudioOutputTest(true, 2, 0).staleVolume("speaker", "speaker", 8);
    new AudioOutputTest(false, 8, 0).staleVolume("aux:headphones", "aux", 2);
    new AudioOutputTest(false, 128, 0).staleVolume("bt:car", "bt:car", 128);
    new AudioOutputTest(true, 2, 0).staleReadback(false);
    new AudioOutputTest(true, 2, 0).staleReadback(true);
    new AudioOutputTest(false, 8, 4).outputLimit(false);
    new AudioOutputTest(false, 8, 4).outputLimit(true);
    savedLimit(false);
    savedLimit(true);
    pairAgain();
    new AudioOutputTest(false, 8, 3).sample();
    new AudioOutputTest(true, 8, 9).switchDuringPrepare();
    new AudioOutputTest(false, 128, 9).switchDuringGain("bt:car", 128);
    new AudioOutputTest(true, 8, 9).switchDuringGain("aux", 2);
    new AudioOutputTest(false, 8, 9).focusLoss();
    for (int route : new int[] {2, 8, 128})
      new AudioOutputTest(route == 2, route, 9).volumeWheel();
    new AudioOutputTest(false, 8, 0).wakeWithVolumeOpen();
    new AudioOutputTest(true, 2, 0).silentSpeaker();
    new AudioOutputTest(true, 2, 0).bluetoothBetweenRestarts();
    new AudioOutputTest(false, 2, 0).speakerOff();
    new AudioOutputTest(true, 2, 4).externalJump();
    new AudioOutputTest(true, 2, 15).limit();
    new AudioOutputTest(true, 2, 3).restrictedStream(false);
    new AudioOutputTest(true, 2, 3).restrictedStream(true);
    System.out.println("Audio output and volume checks passed, picker=" + Boolean.getBoolean("picker"));
  }
}
