package org.rockbox.kids;

import java.io.*;
import java.util.*;

public final class Library {
  public static final class Cover {
    public final String id, title, art, kind, clip;
    public final List<Track> tracks = new ArrayList<Track>();

    Cover(String[] a) {
      id = a[1];
      title = a[2];
      art = a[3];
      kind = a[4];
      clip = a[5];
    }
  }

  public static final class Track {
    public final String id, title, path, clip;
    public String albumArt;

    Track(String[] a) {
      id = a[2];
      title = a[3];
      path = a[4];
      clip = a[5];
    }
  }

  public final List<Cover> covers = new ArrayList<Cover>();

  /** Merge completed discovery on the main thread without duplicating catalog media. */
  public void addBooks(List<Cover> discovered) {
    Set<String> ids = new HashSet<String>();
    Set<String> paths = new HashSet<String>();
    for (Cover cover : covers) {
      ids.add(cover.id);
      for (Track track : cover.tracks) paths.add(AudiobookLibrary.pathKey(track.path));
    }
    for (Cover book : discovered) {
      if (!"book".equals(book.kind) || !ids.add(book.id)) continue;
      Cover unique = new Cover(new String[] {"C", book.id, book.title, book.art, book.kind, book.clip});
      for (Track track : book.tracks)
        if (paths.add(AudiobookLibrary.pathKey(track.path))) unique.tracks.add(track);
      if (!unique.tracks.isEmpty()) covers.add(unique);
    }
  }

  private static String[] fields(String line) throws IOException {
    String[] result = new String[6];
    int start = 0;
    for (int i = 0; i < 5; i++) {
      int end = line.indexOf('\t', start);
      if (end < 0) throw new IOException("Invalid catalog row");
      result[i] = line.substring(start, end);
      start = end + 1;
    }
    if (line.indexOf('\t', start) >= 0) throw new IOException("Invalid catalog row");
    result[5] = line.substring(start);
    return result;
  }

  public static Library read(InputStream input) throws IOException {
    Library lib = new Library();
    Map<String, Cover> byId = new LinkedHashMap<String, Cover>();
    BufferedReader r = new BufferedReader(new InputStreamReader(input, "UTF-8"));
    String line;
    while ((line = r.readLine()) != null) {
      if (line.length() == 0) continue;
      String[] a = fields(line);
      if (a[0].equals("C")) {
        if (byId.containsKey(a[1])) throw new IOException("Duplicate cover");
        Cover c = new Cover(a);
        byId.put(c.id, c);
        lib.covers.add(c);
      } else if (a[0].equals("T")) {
        Cover c = byId.get(a[1]);
        if (c == null) throw new IOException("Unknown cover");
        Track track = new Track(a);
        if (c.kind.equals("album")) track.albumArt = c.art;
        c.tracks.add(track);
      } else throw new IOException("Unknown row");
    }
    for (Cover c : lib.covers)
      if (c.kind.equals("mix") && c.tracks.isEmpty())
        for (Cover a : lib.covers) if (a.kind.equals("album")) c.tracks.addAll(a.tracks);
    Map<String, String> albumArt = new HashMap<String, String>();
    for (Cover c : lib.covers)
      if (c.kind.equals("album")) for (Track t : c.tracks) albumArt.put(t.id, c.art);
    for (Cover c : lib.covers)
      if (c.kind.equals("mix")) for (Track t : c.tracks) t.albumArt = albumArt.get(t.id);
    return lib;
  }
}
