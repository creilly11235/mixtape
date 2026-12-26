package android.bluetooth;

import android.content.Context;
import java.util.LinkedHashSet;
import java.util.Set;

public final class BluetoothAdapter {
  private static final BluetoothAdapter adapter = new BluetoothAdapter();
  public static BluetoothAdapter getDefaultAdapter() { return adapter; }
  public BluetoothProfile profile;
  public final Set<BluetoothDevice> devices = new LinkedHashSet<>();
  public Set<BluetoothDevice> getBondedDevices() { return devices; }
  public boolean isDiscovering() { return true; }
  public boolean isEnabled() { return true; }
  public int getProfileConnectionState(int id) { return devices.isEmpty() ? BluetoothProfile.STATE_DISCONNECTED : BluetoothProfile.STATE_CONNECTED; }
  public static boolean checkBluetoothAddress(String address) { return true; }
  public BluetoothDevice getRemoteDevice(String address) {
    for (BluetoothDevice device : devices) if (address.equals(device.getAddress())) return device;
    return null;
  }
  public boolean getProfileProxy(Context context, BluetoothProfile.ServiceListener listener, int id) {
    if (profile != null) listener.onServiceConnected(id, profile);
    return true;
  }
}
