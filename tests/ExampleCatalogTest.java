import java.io.FileInputStream;
import org.rockbox.kids.Library;

public final class ExampleCatalogTest {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  public static void main(String[] args) throws Exception {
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
