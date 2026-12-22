import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.util.Properties;
import app.mixtape.y1.Player;
import app.mixtape.y1.Library;

public final class ExampleCatalogTest {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }

  private static void sharedSongInMix() throws Exception {
    String tsv =
        "C\tall\tAll songs\tall.jpg\tmix\t\n"
            + "C\ta\tFirst\ta.jpg\talbum\t\n"
            + "T\ta\tsky\tSky\tMusic/Sky.mp3\t\n"
            + "C\tb\tCompilation\tb.jpg\talbum\t\n"
            + "T\tb\tsky\tSky\tMusic/Sky.mp3\t\n"
            + "T\tb\train\tRain\tMusic/Rain.mp3\t\n"
            + "C\tpick\tFavorite\tpick.jpg\tmix\t\n"
            + "T\tpick\tsky\tBlue sky\tMusic/Sky.mp3\t\n";
    Library library = Library.read(new ByteArrayInputStream(tsv.getBytes("UTF-8")));
    PlayerTest.Out out = new PlayerTest.Out();
    Player p = new Player(library, out, new Properties(), 42);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.center();
    if (p.active.tracks.size() != 2) throw new AssertionError("Expected two unique songs");
    String first = out.path;
    p.complete(out.token, true);
    String second = out.path;
    check((first.equals("Music/Sky.mp3") && second.equals("Music/Rain.mp3"))
        || (first.equals("Music/Rain.mp3") && second.equals("Music/Sky.mp3")));
    p.progress(1200, 60000);
    p.checkpoint();
    PlayerTest.Out resumed = new PlayerTest.Out();
    p = new Player(library, resumed, out.saved, 1);
    p.setHeadphonesConnected(true);
    p.wheel(1);
    p.center();
    p.center();
    check(second.equals(resumed.path) && p.positionMs == 1200);
    p.complete(resumed.token, true);
    check(p.paused && resumed.starts == 1);
    Library.Cover pick = library.covers.get(3);
    check(pick.tracks.size() == 1 && pick.tracks.get(0).title.equals("Blue sky"));
    check(pick.tracks.get(0).albumArt.equals("a.jpg"));
    check(p.active.tracks.get(0).albumArt.equals("a.jpg"));
    check(library.covers.get(2).tracks.get(0).albumArt.equals("b.jpg"));
  }

  public static void main(String[] args) throws Exception {
    sharedSongInMix();
    Library library;
    try (FileInputStream input = new FileInputStream("example/catalog.tsv")) {
      library = Library.read(input);
    }
    Library.Cover album = null, mix = null, night = null;
    for (Library.Cover cover : library.covers) {
      if (cover.kind.equals("album")) album = cover;
      if (cover.kind.equals("mix")) mix = cover;
      if (cover.kind.equals("night")) night = cover;
    }
    check(album != null && album.tracks.size() == 2);
    check(night != null && night.tracks.size() == 2);
    check(mix != null && mix.tracks.size() == album.tracks.size());
    for (int i = 0; i < album.tracks.size(); i++) {
      check(mix.tracks.get(i).id.equals(album.tracks.get(i).id));
      check(mix.tracks.get(i).albumArt.equals(album.art));
    }
    System.out.println("Example catalog tests passed");
  }
}
