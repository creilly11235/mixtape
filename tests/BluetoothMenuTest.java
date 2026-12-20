import java.util.*;
import org.rockbox.kids.BluetoothMenu;

public class BluetoothMenuTest {
 static final class Radio implements BluetoothMenu.Radio {
  String call=""; int starts,closes;
  public void start(BluetoothMenu m){starts++;} public void close(){closes++;}
  public void power(boolean b){call="power:"+b;} public void scan(){call="scan";} public void stopScan(){call="stop";}
  public void pair(String id){call="pair:"+id;} public void connect(String id){call="connect:"+id;}
  public void disconnect(String id){call="disconnect:"+id;} public void forget(String id){call="forget:"+id;}
 }
 static void check(boolean x){if(!x)throw new AssertionError();}
 static void select(BluetoothMenu m,String label){for(int i=0;i<m.count();i++)if(m.label(i).equals(label)){m.wheel(i-m.selected());return;}throw new AssertionError("missing "+label);}
 static BluetoothMenu.Device d(String id,String name,boolean paired,boolean connected){return new BluetoothMenu.Device(id,name,paired,connected);}
 public static void main(String[] args){
  final int[] redraw={0},settings={0};Radio r=new Radio();BluetoothMenu m=new BluetoothMenu(r,new Runnable(){public void run(){redraw[0]++;}},new Runnable(){public void run(){settings[0]++;}});
  m.open();m.open();check(r.starts==1);m.update(true,false,false,Collections.<BluetoothMenu.Device>emptyList());select(m,"Bluetooth");m.center();check(r.call.equals("power:true"));
  m.update(true,true,false,Arrays.asList(d("n","Nearby",false,false),d("p","Paired",true,false),d("c","Connected",true,true)));
  check(m.status().equals("Bluetooth on"));check(m.label(2).equals("Connected")&&m.label(3).equals("Paired")&&m.label(4).equals("Nearby"));select(m,"Paired");
  m.update(true,true,true,Arrays.asList(d("p","Paired",true,false),d("c","Connected",true,true),d("x","Another",false,false)));check(m.label(m.selected()).equals("Paired"));
  m.center();check(m.title().equals("Paired"));select(m,"Connect");m.center();check(r.call.equals("connect:p"));m.update(true,true,false,Arrays.asList(d("p","Paired",true,true),d("c","Connected",true,true)));check(m.status().equals("Connected"));select(m,"Forget");m.center();check(m.title().equals("Forget Paired?"));m.center();check(m.title().equals("Paired"));select(m,"Forget");m.center();select(m,"Forget device");m.center();check(r.call.equals("forget:p"));m.update(true,true,false,Arrays.asList(d("c","Connected",true,true)));check(m.status().equals("Forgotten"));
  select(m,"Connected");m.center();m.update(true,true,false,Collections.<BluetoothMenu.Device>emptyList());check(m.title().equals("Bluetooth"));r.call="";check(!r.call.startsWith("disconnect:"));
  select(m,"Bluetooth");m.center();m.center();check(!r.call.equals("power:false"));select(m,"Bluetooth");m.center();select(m,"Turn off");m.center();check(r.call.equals("power:false"));
  m.update(true,true,false,Collections.<BluetoothMenu.Device>emptyList());select(m,"Scan");m.center();check(r.call.equals("scan"));m.update(true,true,true,Collections.<BluetoothMenu.Device>emptyList());select(m,"Stop scan");m.center();check(r.call.equals("stop"));select(m,"System settings");m.center();check(settings[0]==1);check(!m.back());
  m.update(true,true,false,Arrays.asList(d("00:AA:11","Same",true,false),d("00:BB:22","Same",true,false)));check(!m.label(2).equals(m.label(3)));select(m,"Same · AA:11");m.center();select(m,"Connect");m.center();m.message("Connection failed");m.update(true,true,false,Arrays.asList(d("00:AA:11","Same",true,true),d("00:BB:22","Same",true,false)));check(m.status().equals("Connection failed"));m.back();check(m.status().equals(""));
  m.close();m.close();check(r.closes==1);int n=redraw[0];m.update(true,true,false,Collections.<BluetoothMenu.Device>emptyList());check(redraw[0]==n);System.out.println("Bluetooth menu tests passed");
 }
}
