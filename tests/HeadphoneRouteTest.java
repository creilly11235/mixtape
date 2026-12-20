package org.rockbox.kids;

/** Offline tests for API 17 music-route masks and disconnect transitions. */
public final class HeadphoneRouteTest {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  static final class Output implements Player.Output {
    int starts, pauses;
    public void play(String path,boolean clip,int position,int token){starts++;}
    public void stop(){} public void pause(){pauses++;} public void resume(){}
    public void volume(int value){} public boolean exists(String path){return true;}
    public void save(java.util.Properties state){}
  }
  public static void main(String[] args) throws Exception {
    check(!HeadphoneRoute.routeQueryResult(true, true, null));
    check(!HeadphoneRoute.routeQueryResult(true, true, Integer.valueOf(0)));
    for (int bit : new int[] {0x4, 0x8}) {
      check(HeadphoneRoute.privateRoute(true, false, bit));
      check(!HeadphoneRoute.privateRoute(false, true, bit));
      check(!HeadphoneRoute.privateRoute(true, false, bit | 0x2));
    }
    for (int bit : new int[] {0x80, 0x100, 0x200}) {
      check(HeadphoneRoute.privateRoute(false, true, bit));
      check(!HeadphoneRoute.privateRoute(true, false, bit));
      check(!HeadphoneRoute.privateRoute(false, true, bit | 0x2));
    }
    check(!HeadphoneRoute.privateRoute(true, true, 0x4 | 0x40000000));
    check(!HeadphoneRoute.wiredLoss(0, true, true));
    check(HeadphoneRoute.wiredLoss(0, true, false));
    check(HeadphoneRoute.bluetoothLoss(2, 3));
    check(HeadphoneRoute.bluetoothLoss(2, 0));
    check(!HeadphoneRoute.bluetoothLoss(1, 0));
    for (int mask : new int[]{0x4,0x80}) {
      String tsv="C\ts\tStory\t\tstory\t\nT\ts\tt\tTrack\ttrack.mp3\t\n";
      Library library=Library.read(new java.io.ByteArrayInputStream(tsv.getBytes("UTF-8")));
      Output out=new Output();Player p=new Player(library,out,new java.util.Properties(),1);
      p.center();p.center();check(p.paused && p.headphonesRequired && out.starts==0);
      p.setHeadphonesConnected(HeadphoneRoute.routeQueryResult(mask==4,mask==0x80,Integer.valueOf(mask)));
      check(!p.headphonesRequired && p.paused && out.starts==0);
      p.playPause();check(!p.paused && out.starts==1);
      // A failed connection attempt is not loss of an existing audio route.
      if (HeadphoneRoute.bluetoothLoss(1,0)) p.setHeadphonesConnected(false);
      check(!p.paused && out.pauses==0);
      p.setHeadphonesConnected(false);check(p.paused && p.headphonesRequired && out.pauses==1);
      p.playPause();check(p.paused && out.starts==1);
    }
    System.out.println("Headphone route policy tests passed");
  }
}
