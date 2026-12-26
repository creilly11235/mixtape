import app.mixtape.y1.BluetoothMenu;
import app.mixtape.y1.Player;
import java.util.*;

public class BluetoothMenuTest {
  static final class Radio implements BluetoothMenu.RememberingRadio {
    String call = "";
    String remembered;

    public void rememberConnected(String id) {
      remembered = id;
    }
    int starts, closes;
    boolean ready = true;
    public boolean audioReady() { return ready; }
    List<String> connections = new ArrayList<String>();

    public void start(BluetoothMenu m) {
      starts++;
    }

    public void close() {
      closes++;
    }

    public void power(boolean b) {
      call = "power:" + b;
    }

    public void scan() {
      call = "scan";
    }

    public void stopScan() {
      call = "stop";
    }

    public void pair(String id) {
      call = "pair:" + id;
    }

    public void connect(String id) {
      connections.add(id);
      call = "connect:" + id;
    }

    public void disconnect(String id) {
      call = "disconnect:" + id;
    }

    public void forget(String id) {
      call = "forget:" + id;
    }
  }

  static void check(boolean x) {
    if (!x) throw new AssertionError();
  }

  static void select(BluetoothMenu m, String label) {
    for (int i = 0; i < m.count(); i++)
      if (m.label(m.selected()).equals(label)) return;
      else m.wheel(1);
    throw new AssertionError("missing " + label);
  }

  static BluetoothMenu.Device d(String id, String name, boolean paired, boolean connected) {
    return new BluetoothMenu.Device(id, name, paired, connected);
  }

  static void failureFollowsOperation() {
    Radio r = new Radio();
    BluetoothMenu m = new BluetoothMenu(r, () -> {}, () -> {});
    m.open();
    m.update(true, true, false, Arrays.asList(d("a", "A", true, false), d("b", "B", true, false)));
    select(m, "A");
    m.center();
    m.center();
    check(r.call.equals("connect:a"));
    select(m, "Forget");
    m.operationFailed("connect", "a", "Bluetooth connect timed out");
    check(m.detail(m.selected()).isEmpty());
    check(m.detail(0).equals("Turn it on and retry"));
    m.back();
    select(m, "B");
    m.center();
    m.center();
    check(r.call.equals("connect:b"));
    m.operationFailed("connect", "a", "Bluetooth connect timed out");
    check(m.detail(0).equals("Connecting…"));
  }

  static void callbackScenarios() {
    final int[] draws = {0};
    Radio r = new Radio();
    BluetoothMenu m =
        new BluetoothMenu(
            r,
            new Runnable() {
              public void run() {
                draws[0]++;
              }
            },
            new Runnable() {
              public void run() {}
            });
    m.open();
    m.update(
        true,
        true,
        false,
        Arrays.asList(d("00:AA:11", "Same", true, false), d("00:BB:22", "Same", true, false)));
    select(m, "Same · AA:11");
    m.center();
    select(m, "Connect");
    m.center();
    m.update(
        true,
        true,
        false,
        Arrays.asList(d("00:AA:11", "Same", true, false), d("00:BB:22", "Same", true, true)));
    if (!m.status().equals("Connecting…"))
      throw new AssertionError("different same-name device completed pending connection");
    m.update(
        true,
        true,
        false,
        Arrays.asList(d("00:AA:11", "Same", true, true), d("00:BB:22", "Same", true, true)));
    if (!m.status().equals("Connected")) throw new AssertionError("target connection not shown");
    boolean lateFailureOverwrote = false;
    for (String failure :
        new String[] {
          "Audio connection failed", "Audio connect request failed", "Bluetooth connect timed out"
        }) {
      m.message(failure);
      lateFailureOverwrote |= !m.status().equals("Connected");
    }
    for (String failure :
        new String[] {
          "Audio disconnect request failed", "Pairing request failed", "Forget request failed"
        }) {
      m.message(failure);
      m.update(
          true,
          true,
          false,
          Arrays.asList(d("00:AA:11", "Same", true, true), d("00:BB:22", "Same", true, true)));
      if (!m.status().equals(failure))
        throw new AssertionError("refresh hid unrelated error: " + failure);
    }
    m.back();
    m.update(true, true, false, Arrays.asList(d("new", "New", false, false)));
    select(m, "New");
    m.center();
    select(m, "Pair");
    m.center();
    m.back();
    r.call = "";
    m.update(true, true, false, Arrays.asList(d("new", "New", true, false)));
    if (r.call.startsWith("connect:"))
      throw new AssertionError("back during pairing auto-connected");
    m.close();
    int before = draws[0];
    m.message("late");
    m.update(true, true, false, Collections.<BluetoothMenu.Device>emptyList());
    if (draws[0] != before || !m.status().equals(""))
      throw new AssertionError("closed menu accepted stale callback");
    if (lateFailureOverwrote)
      throw new AssertionError("late failure overwrote verified connection");
  }

  static void pairingDialog(boolean bondWhilePaused) throws Exception {
    ListeningSessionTest.Output out = new ListeningSessionTest.Output();
    Player player = new Player(
        ListeningSessionTest.catalog(), out, new Properties(), 1);
    player.setHeadphonesConnected(true);
    player.center();
    player.center();
    player.complete(out.token, true);
    check(!out.paused && "p1".equals(out.path));
    int starts = out.starts;
    player.menu();
    player.menu();
    player.holdMenu();
    player.wheel(1);
    player.center();
    check(player.screen == Player.BLUETOOTH && out.paused);

    Radio r = new Radio();
    BluetoothMenu menu = new BluetoothMenu(r, () -> {}, () -> {});
    menu.open();
    menu.update(true, true, false, Arrays.asList(d("AA:11", "Buds", false, false)));
    select(menu, "Buds");
    menu.center();
    select(menu, "Pair");
    menu.center();
    check(r.call.equals("pair:AA:11"));
    menu.pause();
    List<BluetoothMenu.Device> paired = Arrays.asList(
        d("BB:22", "Buds", true, false), d("AA:11", "Buds", true, false));
    if (bondWhilePaused) menu.update(true, true, false, paired);
    check(r.connections.isEmpty());
    menu.open();
    if (!bondWhilePaused) {
      r.ready = false;
      menu.update(true, true, false, paired);
      if (!r.connections.isEmpty()) throw new AssertionError("audio profile unavailable");
      r.ready = true;
      menu.update(true, true, false, paired);
    }
    if (!r.connections.equals(Arrays.asList("AA:11")))
      throw new AssertionError("pairing dialog lost selected audio target: " + r.connections);
    menu.open();
    menu.update(true, true, false, paired);
    menu.update(true, true, false, Arrays.asList(d("AA:11", "Buds", true, true)));
    player.setHeadphonesConnected(true);
    check(r.connections.size() == 1 && menu.status().equals("Connected"));
    check(player.paused && out.paused && out.starts == starts);
  }

  static void presetsSurviveBack() throws Exception {
    Radio radio = new Radio();
    radio.ready = false;
    ListeningSessionTest.Output out = new ListeningSessionTest.Output();
    Player player = new Player(ListeningSessionTest.catalog(), out, null, 1);
    BluetoothMenu menu = new BluetoothMenu(radio, () -> {}, () -> {}, player);
    menu.open();
    menu.update(true, true, false, Arrays.asList(d("n", "New", false, false)));
    for (String row : Arrays.asList("New", "Name", "Picture", "Also uses cable", "Pair")) {
      select(menu, row);
      menu.center();
    }
    menu.update(true, true, false, Arrays.asList(d("n", "New", true, false)));
    menu.back();
    radio.ready = true;
    menu.update(true, true, false, Arrays.asList(d("n", "New", true, false)));
    check(radio.connections.isEmpty());
    check("My headphones".equals(out.saved.getProperty("output.name.n")));
    check("earbuds".equals(out.saved.getProperty("output.art.n")));
    check("Both".equals(player.selector.connection("bt:n")));
    select(menu, "My headphones");
    check("earbuds".equals(menu.art(menu.selected())));
    select(menu, "Bluetooth");
    check(menu.art(menu.selected()).isEmpty());
  }

  static void connectedDuringPairingDialog() {
    Radio radio = new Radio();
    radio.remembered = "A";
    BluetoothMenu menu = new BluetoothMenu(radio, () -> {}, () -> {});
    menu.open();
    menu.update(true, true, false, Arrays.asList(d("B", "Buds", false, false)));
    select(menu, "Buds");
    menu.center();
    menu.center();
    check(radio.call.equals("pair:B"));
    menu.pause();
    // Android connected without delivering a broadcast to the paused watcher.
    menu.update(true, true, false, Arrays.asList(d("B", "Buds", true, true)));
    menu.open();
    check(menu.status().equals("Connected") && radio.connections.isEmpty());
    menu.close();
    // On relaunch both devices are still bonded and neither is currently connected.
    Radio next = new Radio();
    next.remembered = radio.remembered;
    boolean bonded = Arrays.asList("A", "B").contains(next.remembered);
    if (BluetoothMenu.shouldAutoConnect(true, false, false, true, false, bonded))
      next.connect(next.remembered);
    if (!next.connections.equals(Arrays.asList("B")))
      throw new AssertionError("next launch reconnected " + next.connections);
  }

  static void canceledPairingDoesNotConnect() {
    for (String cancel : Arrays.asList("off", "back", "close", "dialog")) {
      Radio r = new Radio();
      BluetoothMenu menu = new BluetoothMenu(r, () -> {}, () -> {});
      menu.open();
      menu.update(true, true, false, Arrays.asList(d("n", "New", false, false)));
      select(menu, "New");
      menu.center();
      menu.center();
      check(r.call.equals("pair:n"));
      menu.pause();
      if (cancel.equals("off")) menu.update(true, false, false, Collections.emptyList());
      if (cancel.equals("close")) menu.close();
      if (cancel.equals("dialog")) menu.pairingFailed("n", "Pairing canceled");
      menu.open();
      if (cancel.equals("back")) check(menu.back());
      menu.update(true, true, false, Arrays.asList(d("n", "New", true, false)));
      if (!r.connections.isEmpty()) throw new AssertionError("connected after " + cancel);
    }
  }

  static void forgetSavedDevice() throws Exception {
    Radio r = new Radio();
    Player p = new Player(ListeningSessionTest.catalog(), new ListeningSessionTest.Output(), null, 1);
    BluetoothMenu m = new BluetoothMenu(r, () -> {}, () -> {}, p);
    List<BluetoothMenu.Device> devices = Arrays.asList(d("one", "A", true, true), d("two", "B", true, false));
    p.routes.availability(false, devices, 0);
    p.holdMenu();
    p.center();
    p.wheel(2);
    p.center();
    p.wheel(1);
    p.center();
    p.wheel(3);
    p.center();
    m.open();
    m.update(true, true, false, devices);
    check(m.title().equals("Forget B?") && m.label(m.selected()).equals("Cancel"));
    check(!r.call.startsWith("forget"));
    m.center();
    check(p.screen == Player.SETTINGS && p.focusedSetting() == Player.Choice.FORGET);
    p.center();
    m.open();
    m.update(true, true, false, Arrays.asList(d("one", "A", true, true)));
    check(m.title().equals("Bluetooth") && !r.call.startsWith("forget"));
    m.close();
    p.menu();
    p.center();
    m.open();
    m.update(true, true, false, Arrays.asList(d("two", "B", true, false)));
    select(m, "Forget device");
    m.center();
    check(r.call.equals("forget:two"));
  }

  public static void main(String[] args) throws Exception {
    forgetSavedDevice();
    connectedDuringPairingDialog();
    canceledPairingDoesNotConnect();
    presetsSurviveBack();
    pairingDialog(true);
    pairingDialog(false);
    failureFollowsOperation();
    callbackScenarios();
    check(BluetoothMenu.shouldAutoConnect(true, false, false, true, false, true));
    check(!BluetoothMenu.shouldAutoConnect(true, false, true, true, false, true));
    check(!BluetoothMenu.shouldAutoConnect(true, false, false, true, true, true));
    check(!BluetoothMenu.shouldAutoConnect(true, false, false, true, false, false));
    check(!BluetoothMenu.shouldAutoConnect(true, true, false, true, false, true));
    Radio pairRadio = new Radio();
    BluetoothMenu pairMenu =
        new BluetoothMenu(
            pairRadio,
            new Runnable() {
              public void run() {}
            },
            new Runnable() {
              public void run() {}
            });
    pairMenu.open();
    pairMenu.update(true, true, false, Arrays.asList(d("n", "New", false, false)));
    select(pairMenu, "New");
    pairMenu.center();
    select(pairMenu, "Pair");
    pairMenu.center();
    check(pairRadio.call.equals("pair:n"));
    pairMenu.update(true, true, false, Arrays.asList(d("n", "New", true, false)));
    check(pairRadio.call.equals("connect:n"));
    pairRadio.call = "";
    pairMenu.update(true, true, false, Arrays.asList(d("n", "New", true, false)));
    check(pairRadio.call.equals(""));
    pairMenu.update(true, true, false, Arrays.asList(d("n", "New", true, true)));
    check(pairMenu.status().equals("Connected"));
    pairMenu.update(true, true, false, Arrays.asList(d("n", "New", true, false)));
    check(pairMenu.status().equals("Disconnected"));
    final int[] redraw = {0}, settings = {0};
    Radio r = new Radio();
    BluetoothMenu m =
        new BluetoothMenu(
            r,
            new Runnable() {
              public void run() {
                redraw[0]++;
              }
            },
            new Runnable() {
              public void run() {
                settings[0]++;
              }
            });
    m.open();
    m.open();
    check(r.starts == 1);
    m.update(true, false, false, Collections.<BluetoothMenu.Device>emptyList());
    select(m, "Bluetooth");
    m.center();
    check(r.call.equals("power:true"));
    m.update(
        true,
        true,
        false,
        Arrays.asList(
            d("n", "Nearby", false, false),
            d("p", "Paired", true, false),
            d("c", "Connected", true, true)));
    check(m.status().equals("Bluetooth on"));
    check(
        r.call.equals("scan") && m.label(2).equals("My Devices")
            && m.label(3).equals("Connected") && m.detail(3).equals("Connected")
            && m.label(4).equals("Paired") && m.detail(4).equals("Not connected")
            && m.label(5).equals("Nearby Devices") && m.label(6).equals("Nearby"));
    select(m, "Paired");
    m.update(
        true,
        true,
        true,
        Arrays.asList(
            d("p", "Paired", true, false),
            d("c", "Connected", true, true),
            d("x", "Another", false, false)));
    check(m.label(m.selected()).equals("Paired"));
    m.center();
    check(m.title().equals("Paired"));
    select(m, "Connect");
    m.center();
    check(r.call.equals("disconnect:c") && m.detail(m.selected()).equals("Connecting…"));
    m.update(true, true, false,
        Arrays.asList(d("p", "Paired", true, false), d("c", "Connected", true, false)));
    check(r.call.equals("connect:p"));
    m.update(
        true,
        true,
        false,
        Arrays.asList(d("p", "Paired", true, true), d("c", "Connected", true, true)));
    check(m.status().equals("Connected"));
    select(m, "Forget");
    m.center();
    check(m.title().equals("Forget Paired?"));
    m.center();
    check(m.title().equals("Paired"));
    select(m, "Forget");
    m.center();
    select(m, "Forget device");
    m.center();
    check(r.call.equals("forget:p"));
    m.update(true, true, false, Arrays.asList(d("c", "Connected", true, true)));
    check(m.status().equals("Forgotten"));
    select(m, "Connected");
    m.center();
    m.update(true, true, false, Collections.<BluetoothMenu.Device>emptyList());
    check(m.title().equals("Bluetooth"));
    r.call = "";
    check(!r.call.startsWith("disconnect:"));
    select(m, "Bluetooth");
    m.center();
    m.center();
    check(!r.call.equals("power:false"));
    select(m, "Bluetooth");
    m.center();
    select(m, "Turn off");
    m.center();
    check(r.call.equals("power:false"));
    m.update(true, true, false, Collections.<BluetoothMenu.Device>emptyList());
    r.call = "";
    m.update(true, true, true, Collections.<BluetoothMenu.Device>emptyList());
    check(r.call.isEmpty());
    for (int i = 0; i < m.count(); i++) check(!m.label(i).toLowerCase().contains("scan"));
    select(m, "System settings");
    m.center();
    check(settings[0] == 1);
    check(!m.back());
    m.update(
        true,
        true,
        false,
        Arrays.asList(d("00:AA:11", "Same", true, false), d("00:BB:22", "Same", true, false)));
    check(!m.label(2).equals(m.label(3)));
    select(m, "Same · AA:11");
    m.center();
    select(m, "Connect");
    m.center();
    m.message("Connection failed");
    m.update(
        true,
        true,
        false,
        Arrays.asList(d("00:AA:11", "Same", true, true), d("00:BB:22", "Same", true, false)));
    check(m.status().equals("Connected"));
    m.back();
    check(m.status().equals(""));
    m.close();
    m.close();
    check(r.closes == 1);
    int n = redraw[0];
    m.update(true, true, false, Collections.<BluetoothMenu.Device>emptyList());
    check(redraw[0] == n);
    System.out.println("Bluetooth menu tests passed");
  }
}
