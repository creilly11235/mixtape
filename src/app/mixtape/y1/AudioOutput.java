package app.mixtape.y1;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.AtomicFile;
import java.io.*;
import java.util.Properties;

/** Android audio and atomic state adapter. All callbacks are delivered on the main thread. */
public final class AudioOutput implements Player.Output, Player.VolumeEditor {
  private final Context context;
  private final File root;
  private final AtomicFile state;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private MediaPlayer media;
  private float appliedGain = -1;
  private String gainRoute;
  private int gainCeiling;
  private Player player;
  HeadphoneRoute.Identity identity;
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
    state = new AtomicFile(new File(this.context.getFilesDir(), "mixtape-state.properties"));
  }

  private final AudioManager.OnAudioFocusChangeListener focus =
      new AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(int change) {
          if (released || player == null || change >= 0) return;
          tick();
          player.cancelAutomaticResume();
          player.pauseForSafety();
          notifyChange();
        }
      };

  private boolean requestFocus() {
    AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    return manager != null && manager.requestAudioFocus(focus, AudioManager.STREAM_MUSIC,
        AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
  }

  public void bind(Player player) {
    this.player = player;
    requestFocus();
    refreshVolume();
  }

  public static Properties load(Context context) {
    Properties p = new Properties();
    try {
      FileInputStream f =
          new AtomicFile(new File(context.getFilesDir(), "mixtape-state.properties")).openRead();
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
    appliedGain = -1;
    try {
      m.setAudioStreamType(AudioManager.STREAM_MUSIC);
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
            if (serial == generation && !pauseOnReady) finish(serial, token, player.testing);
          }
        };
    handler.postDelayed(clipTimeout, player.testing ? 1000 : 30000);
  }

  private void startPrepared(MediaPlayer m, int serial, int token) {
    // All audio requires a bound policy and a private route unless opted in.
    if (player == null) { stop(); return; }
    if (player.routes.managed()) {
      String key = HeadphoneRoute.key(context, identity);
      if (!player.outputReady() || !player.routes.detected().equals(key)) {
        player.routes.observe(key, android.os.SystemClock.elapsedRealtime());
        player.pauseForSafety();
        notifyChange();
        return;
      }
    } else {
      boolean privateRoute = HeadphoneRoute.connected(context);
      if (!privateRoute && !player.speakerEnabled) {
        player.audioRouteUnavailable();
        notifyChange();
        return;
      }
      if (currentClip && !currentBatteryClip && !privateRoute) {
        player.setHeadphonesConnected(false);
        notifyChange();
        return;
      }
    }
    if (!requestFocus()) {
      player.cancelAutomaticResume();
      player.pauseForSafety();
      notifyChange();
      return;
    }
    try {
      if (!applyVolume(m, volume, false)) {
        player.pauseForSafety();
        notifyChange();
        return;
      }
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
    if (media != null && ready) {
      try {
        if (media.isPlaying()) media.pause();
        // A route announcement can replace the decoder before the next progress poll.
        if (player != null && !currentClip && !seeking) {
          int position = media.getCurrentPosition();
          if (position >= 0) player.progress(position, duration);
        }
      } catch (IllegalStateException e) {
        finish(generation, currentToken, false);
      }
    }
    notifyChange();
  }

  public void resume() {
    pauseOnReady = false;
    if (media != null && ready && !seeking) startPrepared(media, generation, currentToken);
  }

  public void volume(int percent) {
    volume = Math.max(0, Math.min(100, percent));
    if (player != null) refreshVolume(); // Restoring preferences precedes bind().
  }

  @Override public boolean editVolume(int percent) {
    if (player.routes.managed() && !player.outputReady()) return false;
    boolean edit = player.routes.managed() || player.speakerEnabled || HeadphoneRoute.connected(context);
    int next = Math.max(0, Math.min(100, percent));
    if (!applyVolume(ready ? media : null, next, edit)) return false;
    volume = next;
    return true;
  }

  void refreshVolume() {
    applyVolume(ready ? media : null, volume, false);
  }

  // Android can switch STREAM_MUSIC before the route broadcast arrives.
  // Reject that sample before it changes the shared mixer or the saved level.
  private boolean guardMixer(AudioManager audio, MediaPlayer decoder) {
    if (player.routes.selected().isEmpty()
        || HeadphoneRoute.mixerMatches(audio, identity, player.routes.detected())) return true;
    setGain(decoder, 0);
    return false;
  }

  private boolean applyVolume(MediaPlayer decoder, int requested, boolean edit) {
    // Remember a lower limit even if a route change invalidates this sample.
    String route = player.routes.selected();
    gainCeiling = route.equals(gainRoute) ? Math.min(gainCeiling, player.maxVolume) : player.maxVolume;
    gainRoute = route;
    AudioManager audio = null;
    int stream = AudioManager.STREAM_MUSIC;
    int max = 0, index = -1;
    try {
      audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    } catch (RuntimeException unavailable) {
      // A managed output needs a confirmed route before a mixer read.
    }
    if (!guardMixer(audio, decoder)) return false;
    try {
      if (audio != null) max = audio.getStreamMaxVolume(stream);
      if (max > 0) index = audio.getStreamVolume(stream);
    } catch (RuntimeException unavailable) {
      // Keep the per-player limit when a device disallows media volume control.
    }

    if (!guardMixer(audio, decoder)) return false;
    if (edit && index >= 0 && index <= max) {
      int target = (int) ((requested * (long) max + 99) / 100);
      if (index != target) {
        try {
          audio.setStreamVolume(stream, target, 0);
        } catch (RuntimeException denied) {
          // Fixed-volume and restricted devices can ignore or reject a change.
        }
        if (!guardMixer(audio, decoder)) return false;
        try {
          index = audio.getStreamVolume(stream);
        } catch (RuntimeException unavailable) {
          index = -1;
        }
        if (!guardMixer(audio, decoder)) return false;
      }
    }
    // The mixer may jump to full scale before Android delivers any callback.
    // Keep this bound on the decoder itself, including speech and screen-off playback.
    // A higher parental limit alone must never increase playback.
    if (edit) gainCeiling = player.maxVolume;
    float gain = Math.min(requested, gainCeiling) / 100f;
    int deviceVolume = 100;
    String systemLevel = "Unknown";
    if (max > 0 && index >= 0 && index <= max) {
      systemLevel = index + "/" + max;
      // Reserve zero for an actual mute, even on devices with over 200 steps.
      deviceVolume = index == 0 ? 0 : Math.max(1, Math.round(100f * index / max));
      if (index > 0) gain = Math.min(gainCeiling / 100f, requested * (float) max / (100f * index));
    }
    if (player.testing) gain = Math.min(gain, Math.min(.2f, requested / 100f));
    player.setDeviceVolume(deviceVolume, systemLevel);
    setGain(decoder, gain);
    return true;
  }

  private void setGain(MediaPlayer decoder, float gain) {
    if (decoder != null && appliedGain != gain) {
      decoder.setVolume(gain, gain);
      appliedGain = gain;
    }
  }

  private int volume = 50;

  public void tick() {
    if (player != null && player.diagnostics) refreshVolume();
    if (player != null && media != null && ready && !currentClip && !seeking)
      try {
        refreshVolume();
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
      p.store(bytes, "Mixtape player");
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
    AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    if (manager != null) manager.abandonAudioFocus(focus);
    handler.removeCallbacks(notifyUi);
    listener = null;
    stop();
  }
}
