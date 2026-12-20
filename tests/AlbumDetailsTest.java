import java.io.ByteArrayInputStream;
import java.util.Properties;
import org.rockbox.kids.Library;
import org.rockbox.kids.Player;

public final class AlbumDetailsTest {
  private static final class Output implements Player.Output {
    String path; boolean clip; int token;
    public void play(String path, boolean clip, int position, int token) { this.path=path; this.clip=clip; this.token=token; }
    public void stop() {} public void pause() {} public void resume() {} public void volume(int value) {}
    public boolean exists(String path) { return true; }
    public void save(Properties state) {}
  }
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  public static void main(String[] args) throws Exception {
    String tsv = "C\ta\tAlbum\tart\talbum\tvoice/a\nT\ta\tt1\tFirst\tp1\tvoice/1\nT\ta\tt2\tSecond\tp2\tvoice/2\nC\tb\tSingle\tart\talbum\tvoice/b\nT\tb\tt3\tOnly\tp3\tvoice/3\nC\tm\tAll\tart\tmix\tvoice/m\nC\ts\tStory\tart\tstory\tvoice/s\nT\ts\tt4\tStory\tp4\tvoice/4\n";
    Library lib = Library.read(new ByteArrayInputStream(tsv.getBytes("UTF-8")));
    Output out = new Output();
    Player p = new Player(lib, out, new Properties(), 2, true);
    p.setHeadphonesConnected(true);
    p.wheel(1); p.center(); check(p.screen == Player.SHELF); p.wheel(1); p.center();
    check(p.screen == Player.DETAIL && p.detailCover.title.equals("Album") && p.detailSelected == 0);
    p.center(); check(p.screen == Player.PLAYBACK && p.track == 0 && out.path.equals("voice/1"));
    p.complete(out.token, true); check(out.path.equals("p1"));
    p.complete(out.token, true); check(p.track == 1 && out.path.equals("voice/2"));
    p.menu(); check(p.screen == Player.DETAIL && p.detailSelected == 2);
    p.menu(); check(p.screen == Player.SHELF && p.shelf.get(p.selected).title.equals("Album"));
    p.center(); p.wheel(2); p.center(); check(p.track == 1 && out.path.equals("voice/2"));
    p.menu(); p.menu(); p.wheel(1); p.center(); check(p.screen == Player.DETAIL && p.detailCover.title.equals("Single"));
    p.wheel(1); p.center(); check(p.track == 0 && out.path.equals("voice/3"));
    p.menu(); p.playPause(); check(p.screen == Player.PLAYBACK);
    Player original = new Player(lib, new Output(), new Properties(), 2);
    original.setHeadphonesConnected(true);
    original.wheel(1); original.center(); original.wheel(1); original.center();
    check(original.screen == Player.PLAYBACK && !original.albumDetails);
    System.out.println("Album details tests passed");
  }
}
