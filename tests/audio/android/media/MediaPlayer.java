package android.media;

import android.content.Context;

public class MediaPlayer {
  public interface OnPreparedListener { void onPrepared(MediaPlayer p); }
  public interface OnSeekCompleteListener { void onSeekComplete(MediaPlayer p); }
  public interface OnCompletionListener { void onCompletion(MediaPlayer p); }
  public interface OnErrorListener { boolean onError(MediaPlayer p, int what, int extra); }
  public static MediaPlayer current;
  public boolean playing;
  public int position, starts;
  public Runnable onVolume;
  public float left = 1, right = 1;
  public OnPreparedListener prepared;
  private OnSeekCompleteListener seekComplete;
  public MediaPlayer() { current = this; }
  public void setAudioStreamType(int type) {}
  public void setVolume(float l, float r) {
    left = l;
    right = r;
    if (onVolume != null) onVolume.run();
  }
  public void setWakeMode(Context context, int mode) {}
  public void setDataSource(java.io.FileDescriptor file, long offset, long length) {}
  public void setDataSource(String path) {}
  public void setOnPreparedListener(OnPreparedListener listener) { prepared = listener; }
  public void setOnSeekCompleteListener(OnSeekCompleteListener listener) { seekComplete = listener; }
  public void seekTo(int ms) { position = ms; seekComplete.onSeekComplete(this); }
  public void setOnCompletionListener(OnCompletionListener listener) {}
  public void setOnErrorListener(OnErrorListener listener) {}
  public void prepareAsync() {}
  public int getCurrentPosition() { return position; }
  public int getDuration() { return 20000; }
  public void start() { starts++; playing = true; }
  public boolean isPlaying() { return playing; }
  public void pause() { playing = false; }
  public void release() { playing = false; }
}
