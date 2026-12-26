package app.mixtape.y1;

import android.bluetooth.*;
import android.content.Context;
import java.util.*;

public final class BluetoothRoutingTest implements BluetoothProfile {
  private final List<BluetoothDevice> disconnected = new ArrayList<>();
  public int getConnectionState(BluetoothDevice device) { return STATE_CONNECTED; }
  public List<BluetoothDevice> getConnectedDevices() {
    return new ArrayList<>(BluetoothAdapter.getDefaultAdapter().devices);
  }
  public List<BluetoothDevice> getDevicesMatchingConnectionStates(int[] states) {
    throw new AssertionError();
  }
  public boolean disconnect(BluetoothDevice device) { return disconnected.add(device); }

  private static void openingMenu(BluetoothDevice car) {
    BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
    adapter.devices.add(car);
    adapter.profile = new BluetoothRoutingTest();
    Y1Bluetooth radio = new Y1Bluetooth(new Context());
    radio.watch(() -> {});
    adapter.profile = null; // Menu binding accepted, callback still pending.
    BluetoothMenu menu = new BluetoothMenu(radio, () -> {}, () -> {});
    menu.open();
    for (int i = 0; i < menu.count(); i++) {
      if (car.getName().equals(menu.label(i))) {
        if (!"Connected".equals(menu.detail(i))) throw new AssertionError(menu.detail(i));
        menu.close();
        return;
      }
    }
    throw new AssertionError("missing paired device");
  }

  public static void main(String[] args) {
    BluetoothDevice car = new BluetoothDevice("00:00:00:00:00:01");
    BluetoothDevice buds = new BluetoothDevice("00:00:00:00:00:02");
    openingMenu(car);
    for (List<BluetoothDevice> devices : List.of(List.of(car, buds), List.of(buds, car))) {
      BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
      adapter.devices.clear();
      adapter.devices.addAll(devices);
      BluetoothRoutingTest profile = new BluetoothRoutingTest();
      adapter.profile = profile;
      Y1Bluetooth radio = new Y1Bluetooth(new Context());
      radio.watch(() -> {});
      String target = "bt:" + car.getAddress();
      radio.request(target, true);
      if (!profile.disconnected.isEmpty()) throw new AssertionError("automatic request displaced audio");
      radio.request(target, false);
      radio.refreshRouting();
      if (!profile.disconnected.equals(List.of(buds))) throw new AssertionError("disconnect only the extra device once");
    }
  }
}
