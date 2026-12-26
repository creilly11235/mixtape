package android.bluetooth;

public final class BluetoothDevice implements android.os.Parcelable {
  public int describeContents() { return 0; }
  public void writeToParcel(android.os.Parcel parcel, int flags) { throw new UnsupportedOperationException(); }
  private final String address;
  public BluetoothDevice(String address) { this.address = address; }
  public String getAddress() { return address; }
  public String getName() { return "Studio headphones"; }
  public int getBondState() { return 12; } // BOND_BONDED
}
