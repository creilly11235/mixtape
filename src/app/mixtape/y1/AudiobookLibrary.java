package app.mixtape.y1;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;

/** Offline discovery only under Audiobooks/Books/author-or-series/book. Run off the UI thread. */
public final class AudiobookLibrary {
  private static final int MAX_GROUPS = 256, MAX_BOOKS = 2048, MAX_TRACKS = 10000, MAX_ENTRIES_PER_DIR = 4096;
  private static final Charset UTF8 = Charset.forName("UTF-8");
  public static final String COVER_PREFIX = "local-book:";
  private AudiobookLibrary() {}

  static String pathKey(String path) {
    return Normalizer.normalize(path, Normalizer.Form.NFC).toLowerCase(Locale.US);
  }

  private static String id(String path) {
    try {
      byte[] hash = MessageDigest.getInstance("SHA-256").digest(pathKey(path).getBytes(UTF8));
      char[] digits = "0123456789abcdef".toCharArray();
      char[] value = new char[32];
      for (int i = 0; i < 16; i++) {
        value[i * 2] = digits[(hash[i] & 255) >>> 4];
        value[i * 2 + 1] = digits[hash[i] & 15];
      }
      return new String(value);
    } catch (Exception impossible) { throw new IllegalStateException(impossible); }
  }

  private static boolean safeChild(File parent, File child) throws IOException {
    File canonicalChild = child.getCanonicalFile();
    return canonicalChild.equals(child.getAbsoluteFile())
        && canonicalChild.getParentFile().equals(parent.getCanonicalFile());
  }

  private static boolean visible(File file) { return !file.getName().startsWith("."); }
  private static boolean audio(File file) {
    String name = file.getName().toLowerCase(Locale.US);
    return name.endsWith(".mp3") || name.endsWith(".m4a");
  }

  /** Natural numeric ordering without integer overflow; lexical tie-break is deterministic. */
  static final Comparator<File> NATURAL = new Comparator<File>() {
    public int compare(File a, File b) {
      String x = a.getName(), y = b.getName(); int i = 0, j = 0;
      while (i < x.length() && j < y.length()) {
        char cx = x.charAt(i), cy = y.charAt(j);
        if (cx >= '0' && cx <= '9' && cy >= '0' && cy <= '9') {
          int xi = i, yj = j;
          while (xi < x.length() && x.charAt(xi) == '0') xi++;
          while (yj < y.length() && y.charAt(yj) == '0') yj++;
          int xe = xi, ye = yj;
          while (xe < x.length() && x.charAt(xe) >= '0' && x.charAt(xe) <= '9') xe++;
          while (ye < y.length() && y.charAt(ye) >= '0' && y.charAt(ye) <= '9') ye++;
          int n = (xe - xi) < (ye - yj) ? -1 : (xe - xi) == (ye - yj) ? 0 : 1;
          if (n != 0) return n;
          n = x.substring(xi, xe).compareTo(y.substring(yj, ye));
          if (n != 0) return n;
          i = xe; j = ye;
        } else {
          int n = Character.toLowerCase(cx) - Character.toLowerCase(cy);
          if (n != 0) return n;
          i++; j++;
        }
      }
      int n = (x.length() - i) - (y.length() - j);
      return n != 0 ? n : x.compareTo(y);
    }
  };

  private static List<File> children(File dir) {
    File[] files = dir.listFiles();
    if (files == null || files.length > MAX_ENTRIES_PER_DIR) return Collections.emptyList();
    Arrays.sort(files, NATURAL);
    return Arrays.asList(files);
  }

  private static boolean libraryFolder(File file) {
    return visible(file) && !file.getName().equalsIgnoreCase("prompts") && file.isDirectory();
  }

  private static boolean chapter(File file) {
    return visible(file) && file.isFile() && audio(file) && !file.getName().equalsIgnoreCase("title.mp3");
  }

  /** Returns isolated records; call Library.addBooks on the main thread. */
  public static List<Library.Cover> discover(File mediaRoot) throws IOException {
    File root = mediaRoot.getCanonicalFile();
    File audiobooks = new File(root, "Audiobooks");
    File books = new File(audiobooks, "Books");
    List<Library.Cover> result = new ArrayList<Library.Cover>();
    if (!audiobooks.isDirectory() || !safeChild(root, audiobooks)
        || !books.isDirectory() || !safeChild(audiobooks, books)) return result;
    int groups = 0, bookCount = 0, trackCount = 0;
    for (File group : children(books)) {
      if (!libraryFolder(group) || !safeChild(books, group)) continue;
      if (++groups > MAX_GROUPS) break;
      List<File> groupFiles = children(group);
      boolean ungrouped = false;
      for (File file : groupFiles)
        if (chapter(file) && safeChild(group, file)) { ungrouped = true; break; }
      List<File> candidates = ungrouped ? Collections.singletonList(group) : groupFiles;
      for (File book : candidates) {
        if (!libraryFolder(book) || (!ungrouped && !safeChild(group, book))) continue;
        if (++bookCount > MAX_BOOKS) return result;
        String bookPath = "Audiobooks/Books/" + group.getName() + (ungrouped ? "" : "/" + book.getName());
        String art = "", titleClip = "";
        List<File> files = ungrouped ? groupFiles : children(book);
        for (String wanted : new String[] {"cover.jpg", "cover.jpeg", "cover.png", "folder.jpg", "folder.png"}) {
          for (File file : files) {
            if (file.getName().equalsIgnoreCase(wanted) && file.isFile() && safeChild(book, file)) {
              art = COVER_PREFIX + bookPath + "/" + file.getName(); break;
            }
          }
          if (!art.isEmpty()) break;
        }
        for (File file : files)
          if (file.getName().equalsIgnoreCase("title.mp3") && file.isFile() && safeChild(book, file))
            titleClip = bookPath + "/" + file.getName();
        File promptFolder = new File(book, "prompts");
        List<File> prompts = promptFolder.isDirectory() && safeChild(book, promptFolder)
            ? children(promptFolder) : Collections.<File>emptyList();
        Map<String, File> promptNames = new HashMap<String, File>();
        for (File prompt : prompts)
          if (prompt.isFile() && safeChild(promptFolder, prompt))
            promptNames.put(pathKey(prompt.getName()), prompt);
        Library.Cover cover = new Library.Cover(new String[] {"C", "book-" + id(bookPath), book.getName(), art, "book", titleClip});
        for (File file : files) {
          if (!chapter(file) || !safeChild(book, file)) continue;
          if (++trackCount > MAX_TRACKS) return result;
          String path = bookPath + "/" + file.getName();
          String stem = file.getName().substring(0, file.getName().lastIndexOf('.'));
          String title = stem.replaceFirst("^[0-9]{2}-[0-9]{3}\\s+-\\s+", "");
          if (title.length() == 0) title = stem;
          String clip = "";
          File prompt = promptNames.get(pathKey(stem + ".mp3"));
          if (prompt != null) clip = bookPath + "/prompts/" + prompt.getName();
          cover.tracks.add(new Library.Track(new String[] {"T", cover.id, "chapter-" + id(path), title, path, clip}));
        }
        if (!cover.tracks.isEmpty()) result.add(cover);
      }
    }
    return result;
  }

  /** Resolve only discovered cover paths; rejects traversal and symlink escapes. */
  public static File coverFile(File mediaRoot, String value) throws IOException {
    if (value == null || !value.startsWith(COVER_PREFIX)) return null;
    String rel = value.substring(COVER_PREFIX.length());
    String[] parts = rel.split("/", -1);
    if ((parts.length != 4 && parts.length != 5) || !parts[0].equals("Audiobooks") || !parts[1].equals("Books")) return null;
    String filename = parts[parts.length - 1].toLowerCase(Locale.US);
    if (!(filename.equals("cover.jpg") || filename.equals("cover.jpeg") || filename.equals("cover.png") || filename.equals("folder.jpg") || filename.equals("folder.png"))) return null;
    File parent = mediaRoot.getCanonicalFile();
    for (String part : parts) {
      if (part.length() == 0 || part.equals(".") || part.equals("..") || part.startsWith(".")) return null;
      File next = new File(parent, part);
      if (!safeChild(parent, next)) return null;
      parent = next;
    }
    return parent.isFile() ? parent : null;
  }
}
