package app.mixtape.y1;

import java.io.*;
import java.nio.file.*;

final class Fixtures {
  private static String copy(Path root, String name, int seconds) throws IOException {
    Path file = root.resolve(name);
    Files.createDirectories(file.getParent());
    Files.copy(Path.of("fixtures", seconds + name.substring(name.lastIndexOf('.'))), file);
    return name;
  }

  private final java.util.Map<String,Path> media = new java.util.LinkedHashMap<>();

  void setPresent(String id, boolean present) throws IOException {
    Path file = media.get(id);
    if (file == null) throw new IllegalArgumentException("Unknown fixture");
    Path removed = file.resolveSibling(file.getFileName() + ".removed");
    Path from = present ? removed : file;
    if (Files.exists(from)) Files.move(from, present ? file : removed);
  }

  void restoreAll() throws IOException {
    for (String id : media.keySet()) setPresent(id, true);
  }

  Library create(Path root) throws IOException {
    StringBuilder catalog = new StringBuilder("C\tmix\tAll songs\t\tmix\t\n");
    String[][] shows = {
      {"story", "A Little Adventure", "Paper Boat", "The River", "Land Ahoy"},
      {"album", "Neon Radio", "Signal", "Daybreak", "Midnight"},
      {"night", "Sleepy Stars", "Orbit", "Goodnight Moon", "Sunrise"}
    };
    for (String[] show : shows) {
      String id = show[0];
      String folder = (id.equals("album") ? "Music/" : "Audiobooks/") + show[1] + "/";
      String art = id.equals("story") ? "ui/microphone.png" : "fixture/" + id;
      catalog.append(String.join("\t", "C", id, show[1], art, id,
          copy(root, "voice/" + id + ".mp3", 1))).append('\n');
      for (int i = 1; i <= 3; i++) {
        String path = folder + "0" + i + " - " + show[i+1] + (i == 2 ? ".m4a" : ".mp3");
        media.put(id + i, root.resolve(path));
        catalog.append(String.join("\t", "T", id, id + i, show[i+1],
            copy(root, path, 30), copy(root, "voice/" + id + i + ".mp3", 1))).append('\n');
      }
    }
    for (int i = 0; i < 5; i++) copy(root, "voice/home" + i + ".mp3", 1);
    for (String device : new String[]{"player", "headphones", "car", "earbuds", "speaker", "aux"})
      copy(root, "voice/output-" + device + ".mp3", 1);
    for (int n : new int[]{5,10,20}) copy(root, "voice/battery" + n + ".mp3", 2);
    String book = "Audiobooks/Books/Synthetic/Imaginary Book/";
    copy(root, book + "10 - Home.mp3", 30);
    copy(root, book + "2 - Forest.m4a", 30);
    copy(root, book + "._1.mp3", 1);
    copy(root, book + "title.mp3", 1);
    copy(root, book + "prompts/2 - Forest.mp3", 1);
    Path file = Files.writeString(root.resolve("catalog.tsv"), catalog);
    Library library;
    try (InputStream in = Files.newInputStream(file)) { library = Library.read(in); }
    library.addBooks(AudiobookLibrary.discover(root.toFile()));
    return library;
  }
}
