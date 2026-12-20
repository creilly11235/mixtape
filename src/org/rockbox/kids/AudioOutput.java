package org.rockbox.kids;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.AtomicFile;
import java.io.*;
import java.util.Properties;

/** Android audio and atomic state adapter. All callbacks are delivered on the main thread. */
public final class AudioOutput implements Player.Output {
  private final Context context;
  private final File root;
  private final AtomicFile state;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private MediaPlayer media;
  private Player player;
  private int generation;
  private int currentToken;
  private boolean currentClip, currentBatteryClip;
  private boolean ready;
  private boolean pauseOnReady;
  private boolean seeking;
  private int lastPosition = -1;
  private long lastAdvance;
  private int duration;
  private boolean visible = true, released;
  private Runnable listener, prepareTimeout, clipTimeout;
  private Properties lastSaved;
  private final Runnable notifyUi =
      new Runnable() {
        public void run() {
          if (!released && listener != null) listener.run();
        }
      };
  private final Runnable poll =
      new Runnable() {
        public void run() {
          if (media == null || !ready || pauseOnReady || currentClip || seeking) return;
          tick();
          if (media != null && ready && !pauseOnReady && !currentClip && !seeking)
            handler.postDelayed(this, visible ? 500 : 5000);
        }
      };

  /** Listener and lifecycle methods must be called on the main thread. */
  public void setListener(Runnable listener) {
    this.listener = listener;
  }

  public void setVisible(boolean visible) {
    this.visible = visible;
    schedulePoll();
  }

  private void notifyChange() {
    handler.removeCallbacks(notifyUi);
    if (!released && listener != null) handler.post(notifyUi);
  }

  private void schedulePoll() {
    handler.removeCallbacks(poll);
    if (!released && media != null && ready && !pauseOnReady && !currentClip && !seeking)
      handler.postDelayed(poll, visible ? 500 : 5000);
  }

  private void clearTimers() {
    handler.removeCallbacks(poll);
    if (prepareTimeout != null) handler.removeCallbacks(prepareTimeout);
    if (clipTimeout != null) handler.removeCallbacks(clipTimeout);
    prepareTimeout = null;
    clipTimeout = null;
  }

  public AudioOutput(Context context, File mediaRoot) {
    this.context = context.getApplicationContext();
    root = mediaRoot;
    state = new AtomicFile(new File(this.context.getFilesDir(), "kids-state.properties"));
  }

  public void bind(Player player) {
    this.player = player;
  }

  public static Properties load(Context context) {
    Properties p = new Properties();
    try {
      FileInputStream f =
          new AtomicFile(new File(context.getFilesDir(), "kids-state.properties")).openRead();
      try {
        p.load(f);
      } finally {
        f.close();
      }
    } catch (IOException ignored) {
    } catch (IllegalArgumentException ignored) {
      p.clear();
    }
    return p;
  }

  private File mediaFile(String path) throws IOException {
    return MediaPaths.resolve(root, path);
  }

  public boolean exists(String path) {
    try {
      if (path.startsWith("voice/")) {
        AssetFileDescriptor f = context.getAssets().openFd(path);
        f.close();
        return true;
      }
      return mediaFile(path).isFile();
    } catch (IOException e) {
      return false;
    }
  }

  public void play(String path, boolean clip, final int positionMs, final int token) {
    stop();
    final int serial = ++generation;
    currentToken = token;
    currentClip = clip;
    currentBatteryClip = clip && ("voice/battery20.mp3".equals(path)
        || "voice/battery10.mp3".equals(path) || "voice/battery5.mp3".equals(path));
    lastPosition = -1;
    lastAdvance = android.os.SystemClock.elapsedRealtime();
    ready = false;
    pauseOnReady = false;
    seeking = false;
    duration = 0;
    final MediaPlayer m = new MediaPlayer();
    media = m;
    try {
      float level = Math.max(0, Math.min(100, volume)) / 100f;
      m.setVolume(level, level);
    } catch (IllegalStateException ignored) {
    }
    try {
      m.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
      if (clip && path.startsWith("voice/")) {
        AssetFileDescriptor fd = context.getAssets().openFd(path);
        try {
          m.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
        } finally {
          fd.close();
        }
      } else if (!clip || (path.startsWith("Audiobooks/Books/") && path.toLowerCase(java.util.Locale.ROOT).endsWith(".mp3"))) {
        m.setDataSource(mediaFile(path).getPath());
      } else throw new IOException("Invalid local speech path");
      m.setOnPreparedListener(
          new MediaPlayer.OnPreparedListener() {
            public void onPrepared(MediaPlayer p) {
              if (serial != generation) return;
              ready = true;
              if (prepareTimeout != null) handler.removeCallbacks(prepareTimeout);
              duration = p.getDuration();
              notifyChange();
              if (positionMs > 0) {
                seeking = true;
                p.setOnSeekCompleteListener(
                    new MediaPlayer.OnSeekCompleteListener() {
                      public void onSeekComplete(MediaPlayer mp) {
                        if (serial == generation) {
                          seeking = false;
                          if (!pauseOnReady) startPrepared(mp, serial, token);
                        }
                      }
                    });
                p.seekTo(positionMs);
              } else if (!pauseOnReady) startPrepared(p, serial, token);
            }
          });
      m.setOnCompletionListener(
          new MediaPlayer.OnCompletionListener() {
            public void onCompletion(MediaPlayer p) {
              finish(serial, token, true);
            }
          });
      m.setOnErrorListener(
          new MediaPlayer.OnErrorListener() {
            public boolean onError(MediaPlayer p, int what, int extra) {
              finish(serial, token, false);
              return true;
            }
          });
      m.prepareAsync();
      prepareTimeout =
          new Runnable() {
            public void run() {
              if (serial == generation && !ready) finish(serial, token, false);
            }
          };
      handler.postDelayed(prepareTimeout, 15000);
    } catch (Exception e) {
      finish(serial, token, false);
    }
  }

  private void scheduleClipTimeout(final int serial, final int token) {
    if (clipTimeout != null) handler.removeCallbacks(clipTimeout);
    clipTimeout =
        new Runnable() {
          public void run() {
            if (serial == generation && !pauseOnReady) finish(serial, token, false);
          }
        };
    handler.postDelayed(clipTimeout, 30000);
  }

  private void startPrepared(MediaPlayer m, int serial, int token) {
    // All audio requires a bound policy and a private route unless opted in.
    if (player == null) { stop(); return; }
    boolean privateRoute = HeadphoneRoute.connected(context);
    if (!privateRoute && player != null && !player.speakerEnabled) {
      player.audioRouteUnavailable();
      notifyChange();
      return;
    }
    // Spoken titles remain private even if speaker media is enabled.
    if (currentClip && !currentBatteryClip && !privateRoute) {
      if (player != null) player.setHeadphonesConnected(false);
      else stop();
      notifyChange();
      return;
    }
    try {
      m.start();
      lastAdvance = android.os.SystemClock.elapsedRealtime();
      if ((!currentClip || currentBatteryClip) && player != null) player.started(token);
      if (currentClip) scheduleClipTimeout(serial, token);
      schedulePoll();
      notifyChange();
    } catch (IllegalStateException e) {
      finish(serial, token, false);
    }
  }

  private void finish(final int serial, final int token, final boolean success) {
    handler.post(
        new Runnable() {
          public void run() {
            if (serial != generation) return;
            clearTimers();
            if (media != null) {
              media.release();
              media = null;
            }
            ready = false;
            if (player != null) player.complete(token, success);
            notifyChange();
          }
        });
  }

  public void stop() {
    generation++;
    clearTimers();
    if (media != null) {
      media.release();
      media = null;
    }
    ready = false;
  }

  public void pause() {
    pauseOnReady = true;
    handler.removeCallbacks(poll);
    if (clipTimeout != null) handler.removeCallbacks(clipTimeout);
    if (media != null && ready && media.isPlaying()) media.pause();
    notifyChange();
  }

  public void resume() {
    pauseOnReady = false;
    if (media != null && ready && !seeking) startPrepared(media, generation, currentToken);
  }

  public void volume(int percent) {
    if (media != null) {
      float v = Math.max(0, Math.min(100, percent)) / 100f;
      media.setVolume(v, v);
    }
    volume = percent;
  }

  private int volume = 50;

  public void tick() {
    if (player != null && media != null && ready && !currentClip && !seeking)
      try {
        int position = media.getCurrentPosition();
        long now = android.os.SystemClock.elapsedRealtime();
        if (position != lastPosition) {
          player.progress(position, duration);
          if (visible) notifyChange();
        }
        if (!media.isPlaying() || position != lastPosition) {
          lastPosition = position;
          lastAdvance = now;
        } else if (now - lastAdvance > 30000) finish(generation, currentToken, false);
      } catch (IllegalStateException e) {
        finish(generation, currentToken, false);
      }
  }

  public void save(Properties p) {
    if (lastSaved != null && lastSaved.equals(p)) return;
    FileOutputStream f = null;
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      p.store(bytes, "Rock Box Kids player");
      f = state.startWrite();
      f.write(bytes.toByteArray());
      state.finishWrite(f);
      lastSaved = new Properties();
      lastSaved.putAll(p);
    } catch (IOException e) {
      if (f != null) state.failWrite(f);
    }
  }

  public void release() {
    released = true;
    handler.removeCallbacks(notifyUi);
    listener = null;
    stop();
  }
}
