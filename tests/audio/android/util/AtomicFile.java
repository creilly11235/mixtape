package android.util;
import java.io.*;

public class AtomicFile {
  private final File path;
  public AtomicFile(File path) { this.path = path; }
  public FileInputStream openRead() throws IOException { return new FileInputStream(path); }
  public FileOutputStream startWrite() throws IOException { return new FileOutputStream(path); }
  public void finishWrite(FileOutputStream out) throws IOException { out.close(); }
}
