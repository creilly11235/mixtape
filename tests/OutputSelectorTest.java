import app.mixtape.y1.*;
import java.util.*;

public class OutputSelectorTest {
  static BluetoothMenu.Device device(String id, boolean connected) {
    return new BluetoothMenu.Device(id, id, true, connected);
  }

  static void savedDevices() throws Exception {
    Player duplicates = new Player(PlayerTest.catalog(), new PlayerTest.Out(), null, 1);
    String longName = "Studio wireless headphones with a very long name";
    duplicates.routes.availability(false, Arrays.asList(
        new BluetoothMenu.Device("00:AA:11", longName, true, false),
        new BluetoothMenu.Device("00:BB:22", longName, true, false)), 0);
    assert duplicates.selector.label("bt:00:AA:11").startsWith("AA:11 · ");
    assert duplicates.selector.label("aux:00:BB:22").startsWith("BB:22 · ");
    duplicates.holdMenu();
    duplicates.wheel(2);
    duplicates.center();
    duplicates.center();
    assert duplicates.settings.label(3).startsWith("AA:11 · ");
    assert duplicates.settings.label(4).startsWith("BB:22 · ");

    Properties old = new Properties();
    old.setProperty("output.cable.A:1", "true");
    PlayerTest.Out out = new PlayerTest.Out();
    Player p = new Player(PlayerTest.catalog(), out, old, 1);
    p.routes.availability(false, Arrays.asList(device("B", false), device("A:1", false)), 0);
    assert p.selector.saved().equals(Arrays.asList("bt:A:1", "bt:B"));
    assert p.selector.connection("bt:A:1").equals("Both");
    assert p.selector.connection("bt:B").equals("Bluetooth");
    p.selector.configure("bt:B", "Blue", "earbuds", "Bluetooth");
    p.selector.configure("bt:A:1", "Blue", "earbuds", "Both");
    assert !p.selector.label("bt:B").equals(p.selector.label("aux:A:1"));
    p.selector.configure("bt:B", "", "headphones", "Bluetooth");
    p.selector.configure("bt:A:1", "Blue", "earbuds", "AUX");
    p = new Player(PlayerTest.catalog(), out, out.saved, 1);
    p.routes.availability(true, null, 1);
    p.routes.startup("aux", 2);
    p.wheel(1);
    assert p.selector.choice().equals("aux:A:1");
    assert p.selector.label("aux:A:1").equals("Blue");
    assert p.selector.art("aux:A:1").equals("earbuds");
    p.center();
    assert p.routes.selected().equals("aux:A:1");
    p.selector.configure("bt:A:1", "", "car", "Bluetooth");
    assert p.routes.selected().equals("aux:A:1");
    assert p.selector.label("bt:A:1").equals("A:1");
    p.routes.manual();
    assert p.selector.choice().equals("bt:A:1");
    p.center();
    assert p.routes.pending().equals("bt:A:1");
  }

  static void disabledBluetooth() throws Exception {
    PlayerTest.Out out = new PlayerTest.Out();
    Player p = new Player(PlayerTest.catalog(), out, null, 1);
    p.routes.availability(false, Arrays.asList(device("A", true)), 0);
    p.routes.startup("bt:A", 0);
    p.routes.choose("bt:A");
    p.selector.configure("bt:A", "Blue", "earbuds", "AUX");
    assert p.outputReady() && p.routes.selected().equals("bt:A");
    p = new Player(PlayerTest.catalog(), out, out.saved, 1);
    p.routes.availability(false, Arrays.asList(device("A", true)), 1);
    p.routes.startup("bt:A", 2);
    assert !p.outputReady() && p.selector.choice().equals("aux:A");
    p.routes.availability(false, Collections.<BluetoothMenu.Device>emptyList(), 3);
    assert p.selector.saved().isEmpty();
    p.routes.availability(false, Arrays.asList(device("A", false)), 4);
    assert p.selector.connection("bt:A").equals("Bluetooth");
    assert p.selector.label("bt:A").equals("A");
  }

  static void removedWhileChoosing() throws Exception {
    Player p = new Player(PlayerTest.catalog(), new PlayerTest.Out(), null, 1);
    p.routes.availability(false, Arrays.asList(device("A", false)), 0);
    p.selector.configure("bt:A", "Speaker", "speaker", "Both");
    p.routes.startup("", 0);
    p.wheel(1);
    p.center();
    p.wheel(1);
    assert p.selector.choice().equals("aux:A");
    p.routes.availability(false, Collections.<BluetoothMenu.Device>emptyList(), 1);
    assert p.selector.choice().equals("aux");
    p.wheel(1);
    assert p.selector.choice().equals("skip");
  }

  static void attachedProfile(String mode) throws Exception {
    Player p = new Player(PlayerTest.catalog(), new PlayerTest.Out(), null, 1);
    p.routes.availability(true, Arrays.asList(device("A", false), device("B", true)), 0);
    p.selector.configure("bt:A", "Blue", "headphones", mode);
    p.routes.startup("bt:B", 0);
    p.wheel(1);
    if (mode.equals("Both")) {
      assert p.selector.status().equals("Cable plugged in");
      p.center();
      assert p.selector.status().equals("Bluetooth · Not connected");
      p.wheel(1);
    }
    assert p.selector.choice().equals("aux:A");
    assert p.selector.status().equals("Cable plugged in");
    p.center();
    assert p.routes.pending().equals("aux:A") && p.selector.status().equals("Switching to cable");
  }

  static void unavailableSpeaker(String detected, String expected) throws Exception {
    Player p = new Player(PlayerTest.catalog(), new PlayerTest.Out(), null, 1);
    p.speakerEnabled = true;
    p.routes.startup(detected, 0);
    p.wheel(1);
    p.center();
    assert p.routes.pending().equals("speaker");
    assert p.selector.status().equals(expected) : p.selector.status();
    p.routes.tick(10000);
    assert p.routes.failed().equals("speaker");
    assert p.selector.status().equals(expected) : p.selector.status();
  }

  public static void main(String[] args) throws Exception {
    attachedProfile("AUX");
    attachedProfile("Both");
    unavailableSpeaker("", "Speaker unavailable");
    unavailableSpeaker("bt:", "Speaker unavailable");
    unavailableSpeaker("aux", "Unplug the cable");
    unavailableSpeaker("bt:studio", "Disconnect Bluetooth");
    removedWhileChoosing();
    disabledBluetooth();
    savedDevices();
    Properties saved = new Properties();
    saved.setProperty("output", "aux:A");
    saved.setProperty("output.cable.A", "true");
    saved.setProperty("output.name.A", "My Car");
    saved.setProperty("output.art.A", "car");
    PlayerTest.Out out = new PlayerTest.Out();
    Player p = new Player(PlayerTest.catalog(), out, saved, 1, false);
    p.selector.devices(Arrays.asList(device("B", true), device("A", false)));
    p.routes.startup("", 0);
    assert p.selector.choice().equals("bt:A");
    assert p.selector.label("bt:A").equals("My Car");
    p.selector.devices(Arrays.asList(device("A", true), device("B", false)));
    assert p.selector.choice().equals("bt:A");
    p.wheel(1);
    assert p.selector.choice().equals("bt:B");
    p.wheel(1);
    assert p.selector.choice().equals("skip");
    p.wheel(1);
    assert p.selector.choice().equals("aux");
    p.wheel(1);
    p.center();
    assert p.selector.choice().equals("aux:A");
    p.wheel(-1);
    assert p.selector.choice().equals("bt:A");
    p.center();
    assert p.routes.pending().equals("bt:A");
    p.routes.tick(10000);
    assert p.routes.failed().equals("bt:A");
    p.center();
    p.routes.observe("bt:A", 12000);
    assert p.routes.selected().equals("bt:A") && !p.selector.visible();
    assert out.path.equals("voice/output-car.mp3");
    p.selector.arrival("bt:B");
    assert !p.selector.visible();
    p.complete(out.token, true);
    p.complete(out.token, true);
    PlayerTest.start(p, out);
    p.started(out.token);
    assert p.recordingPlaying();
    p.selector.arrival("bt:B");
    assert p.selector.choice().equals("bt:A") && !p.paused;
    p.routes.tick(19000);
    p.selector.arrival("bt:B");
    assert p.selector.seconds() == 1;
    p.routes.tick(20000);
    assert !p.selector.visible() && !p.paused;
    p.selector.arrival("bt:B");
    p.wheel(1);
    p.center();
    assert p.paused && p.routes.pending().equals("bt:B");
    p.routes.observe("bt:B", 21000);
    assert p.paused;
    p.complete(out.token, true);
    p.playPause();
    p.selector.arrival("aux");
    assert p.paused && p.selector.choice().equals("aux");
    p.routes.observe("aux", 22000);
    p.center();
    assert p.paused && p.routes.selected().equals("aux");
  }
}
