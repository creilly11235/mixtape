package app.mixtape.y1;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.List;

/** Offline host tests for bounded discovery and catalog deduplication. */
public final class AudiobookLibraryTest {
  private static void check(boolean value) { if (!value) throw new AssertionError(); }
  private static void file(File parent, String name) throws Exception {
    File f = new File(parent, name); check(f.createNewFile());
  }
  public static void main(String[] args) throws Exception {
    File root = Files.createTempDirectory("books-test-").toFile();
    File books = new File(root, "Audiobooks/Books"); check(books.mkdirs());
    File series = new File(books, "Series 1"); check(series.mkdir());
    File grouped = new File(series, "Book 2"); check(grouped.mkdir());
    file(grouped, "01-010 - Chapter ten.mp3"); file(grouped, "01-002 - Chapter two.m4a");
    file(grouped, "title.mp3"); file(grouped, "cover.jpg"); file(grouped, "._garbage.mp3");
    File prompts = new File(grouped, "prompts"); check(prompts.mkdir());
    file(prompts, "01-002 - Chapter two.mp3"); file(prompts, "unrelated.mp3");
    // Even if a book loses its last chapter, announcements must never become books.
    for (File parent : new File[] {books, series}) {
      File incomplete = new File(parent, "Incomplete"); check(incomplete.mkdir());
      file(incomplete, "title.mp3");
      File clips = new File(incomplete, "prompts"); check(clips.mkdir());
      file(clips, "01.mp3");
      File reserved = new File(parent, "PrOmPtS"); check(reserved.mkdir());
      file(reserved, "02.mp3");
    }
    File solo = new File(books, "Ungrouped"); check(solo.mkdir()); file(solo, "1 - One.mp3");
    File numbered = new File(root, "Audiobooks/04 - Story Collection"); check(numbered.mkdir()); file(numbered, "001.mp3");
    File outside = Files.createTempDirectory("books-outside-").toFile();
    file(outside, "outside.mp3");
    Files.createSymbolicLink(new File(books, "Escape").toPath(), outside.toPath());
    List<Library.Cover> found = AudiobookLibrary.discover(root);
    if (found.size() != 2) throw new AssertionError("Expected two books, found " + found.size());
    check(found.get(1).tracks.size() == 1
        && found.get(1).tracks.get(0).path.endsWith("/Ungrouped/1 - One.mp3"));
    Library.Cover first = found.get(0);
    check(first.title.equals("Book 2") && first.kind.equals("book") && first.tracks.size() == 2);
    check(first.tracks.get(0).title.equals("Chapter two"));
    check(first.tracks.get(0).path.endsWith("01-002 - Chapter two.m4a"));
    check(first.tracks.get(1).title.equals("Chapter ten"));
    check(first.clip.endsWith("/title.mp3") && first.tracks.get(0).clip.endsWith("/prompts/01-002 - Chapter two.mp3"));
    check(first.tracks.get(1).clip.isEmpty());
    check(AudiobookLibrary.coverFile(root, first.art).getName().equals("cover.jpg"));
    check(AudiobookLibrary.coverFile(root, "local-book:Audiobooks/Books/../outside/cover.jpg") == null);
    List<Library.Cover> again = AudiobookLibrary.discover(root);
    check(again.get(0).id.equals(first.id) && again.get(0).tracks.get(0).id.equals(first.tracks.get(0).id));
    String catalog = "C\tknown\tKnown\t\tstory\t\nT\tknown\tknown1\tKnown\t" + first.tracks.get(0).path + "\t\n";
    Library library = Library.read(new ByteArrayInputStream(catalog.getBytes("UTF-8")));
    library.addBooks(found); library.addBooks(again);
    check(library.covers.size() == 3 && library.covers.get(1).tracks.size() == 1);
    System.out.println("Audiobook discovery tests passed");
  }
}
