package android.content.res;

public final class AssetManager {
  public AssetFileDescriptor openFd(String path) throws java.io.IOException {
    if (!"voice/home0.mp3".equals(path)) throw new java.io.IOException();
    return new AssetFileDescriptor();
  }
}
