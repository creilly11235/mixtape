import app.mixtape.y1.*;
import java.util.*;

public class OutputSelectorTest {
  static BluetoothMenu.Device device(String id, boolean connected) {
    return new BluetoothMenu.Device(id, id, true, connected);
  }

  public static void main(String[] args) throws Exception {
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
