package app.mixtape.y1;

import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Environment;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import java.io.InputStream;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.LinkedHashMap;
import java.util.Map;

/** The 480 x 360 child-facing screen. Input and playback remain in Player. */
public final class MixtapeView extends View {
  private static final int NAVY = Color.rgb(21, 34, 71),
      YELLOW = 0xffffcf32,
      CORAL = 0xffff7059,
      DISCONNECTED = 0xffdf3037,
      INDIGO = 0xff353486,
      CREAM = 0xfffff9e7,
      INK = 0xff101721,
      CYAN = 0xff25b8df,
      TURQUOISE = 0xff64d4c7;
  private static final String[] HOME_NAMES = {"Short Stories", "Music", "Nighttime Stories", "Audiobooks", "Audio Output"};
  private final Player player;
  private BluetoothMenu bluetooth;

  public void setBluetoothMenu(BluetoothMenu menu) { bluetooth = menu; }
  public void refreshBluetooth() { if (player.screen == Player.BLUETOOTH) invalidate(); }
  private long redrawAt;
  private final Runnable delayedRedraw =
      new Runnable() {
        public void run() {
          redrawAt = 0;
          invalidate();
        }
      };

  private void cancelScheduledRedraw() {
    removeCallbacks(delayedRedraw);
    redrawAt = 0;
  }

  private void scheduleRedraw(long delay) {
    long due = SystemClock.uptimeMillis() + Math.max(1, delay);
    if (redrawAt != 0 && redrawAt <= due) return;
    removeCallbacks(delayedRedraw);
    redrawAt = due;
    postDelayed(delayedRedraw, Math.max(1, due - SystemClock.uptimeMillis()));
  }

  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final Map<String, Bitmap> cache =
      new LinkedHashMap<String, Bitmap>(12, 0.75f, true) {
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> entry) {
          return size() > 6;
        }
      };
  private Bitmap skate, startupArt, microphone;
  private boolean lastBatteryWarning, lastSelector;
  private boolean lastConnecting;
  private String lastRoute = "";
  private int lastBatteryWarningLevel;
  private long batteryOverlayUntil;
  private ExecutorService coverWorker;
  private final Set<String> coverPending = new HashSet<String>();
  private final Set<String> coverMissing = new HashSet<String>();
  private int coverGeneration;
  private boolean splash = true;
  private int battery = 100, direction = 0;
  private boolean charging;
  private MediaRoute.Output output = MediaRoute.Output.NONE;
  private long movedAt = 0, titleSince = 0;
  private String titleKey = "", lastError, titleFirst, titleSecond;
  private boolean titleOneLine, titleReduced;
  private float titleSize = -1, titleMax = -1, titleWidth;
  private int lastProgress = -1, lastVolume = -1, lastCap = -1, lastSetting = -1;
  private String lastUpdateStatus = "";
  private boolean lastPaused, lastSpeaking, lastSpoken, lastTrackSelection, lastAdjusting, lastSpeaker, lastHeadphonesRequired, lastUpdateAvailable;
  private Library.Cover lastActive;
  private final Rect sourceRect = new Rect();
  private final RectF workRect = new RectF();
  private final Path workPath = new Path();
  private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  private final Paint.FontMetrics titleMetrics = new Paint.FontMetrics();
  private Library.Cover cachedDetail;
  private String cachedDetailHeading;
  private String[] cachedDetailLabels, cachedDetailShort;
  private float[] cachedDetailWidths;
  private final ContentObserver motionObserver =
      new ContentObserver(new Handler()) {
        @Override
        public void onChange(boolean selfChange) {
          readMotionSetting();
          cancelScheduledRedraw();
          invalidate();
        }
      };
  private int lastScreen = -1, lastHome = -1, lastSelected = -1, lastTrack = -1, lastDetail = -1;
  private boolean animateMotion = true;
  private boolean selectionMotion = false, screenMotion = false, trackMotion = false;
  private final Typeface heavy = Typeface.create("sans-serif-black", Typeface.BOLD);

  public MixtapeView(Context context, Player player) {
    super(context);
    this.player = player;
    skate = asset("ui/skate.png");
    startupArt = asset("ui/startup.png");
    microphone = asset("ui/microphone.png");
    setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    readMotionSetting();
  }

  private void readMotionSetting() {
    try {
      animateMotion =
          Settings.Global.getFloat(getContext().getContentResolver(), "animator_duration_scale", 1f)
              > 0;
    } catch (Exception ignored) {
      animateMotion = true;
    }
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    try {
      getContext()
          .getContentResolver()
          .registerContentObserver(
              Settings.Global.getUriFor("animator_duration_scale"), false, motionObserver);
    } catch (RuntimeException ignored) {
    }
    readMotionSetting();
  }

  @Override
  protected void onDetachedFromWindow() {
    cancelScheduledRedraw();
    coverGeneration++;
    if (coverWorker != null) { coverWorker.shutdownNow(); coverWorker = null; }
    coverPending.clear();
    try {
      getContext().getContentResolver().unregisterContentObserver(motionObserver);
    } catch (RuntimeException ignored) {
    }
    super.onDetachedFromWindow();
  }

  public void refresh(int direction) {
    int progress =
        player.durationMs > 0
            ? (int)
                (332L
                    * Math.max(0, Math.min(player.positionMs, player.durationMs))
                    / player.durationMs)
            : 0;
    boolean changed =
        player.screen == Player.SETTINGS || lastSelector || player.selector.visible() || !lastRoute.equals(player.routes.selected())
            || lastConnecting != connecting()
            || lastScreen != player.screen
            || lastHome != player.home
            || lastSelected != player.selected
            || lastDetail != player.detailSelected
            || lastTrack != player.track
            || lastActive != player.active
            || lastPaused != player.paused
            || lastSpeaking != player.speaking
            || lastSpoken != player.spoken
            || lastTrackSelection != player.trackSelection
            || lastSpeaker != player.speakerEnabled
            || lastHeadphonesRequired != player.headphonesRequired
            || lastUpdateAvailable != player.updateAvailable
            || !lastUpdateStatus.equals(player.updateStatus)
            || lastBatteryWarning != player.batteryWarningVisible
            || lastBatteryWarningLevel != player.batteryWarningLevel
            || lastAdjusting != player.adjusting
            || lastSetting != player.setting
            || lastCap != player.maxVolume
            || lastVolume != player.listeningVolume()
            || (player.screen == Player.PLAYBACK && progress != lastProgress)
            || (lastError == null ? player.error != null : !lastError.equals(player.error));
    boolean selectionChanged =
        lastScreen == player.screen
            && ((player.screen == Player.HOME && lastHome != player.home)
                || (player.screen == Player.SHELF && lastSelected != player.selected)
                || (player.screen == Player.DETAIL && lastDetail != player.detailSelected));
    boolean screenChanged = lastScreen != -1 && lastScreen != player.screen;
    boolean trackChanged =
        lastScreen == Player.PLAYBACK
            && player.screen == Player.PLAYBACK
            && lastTrack != player.track;
    if (selectionChanged || screenChanged || trackChanged) {
      selectionMotion = selectionChanged;
      screenMotion = screenChanged;
      trackMotion = trackChanged;
    }
    if (animateMotion && (selectionChanged || screenChanged || trackChanged)) {
      this.direction =
          direction == 0
              ? (screenChanged
                  ? (player.screen == Player.HOME || player.screen == Player.SHELF ? -1 : 1)
                  : 1)
              : direction;
      movedAt = SystemClock.uptimeMillis();
    }
    if (player.batteryWarningVisible && !lastBatteryWarning
        && player.screen == Player.PLAYBACK && screenAwake()) {
      batteryOverlayUntil = SystemClock.uptimeMillis() + 2000;
    } else if (!player.batteryWarningVisible || player.screen != Player.PLAYBACK) {
      batteryOverlayUntil = 0;
    }
    lastBatteryWarning = player.batteryWarningVisible;
    lastBatteryWarningLevel = player.batteryWarningLevel;
    lastDetail = player.detailSelected;
    lastProgress = progress;
    lastActive = player.active;
    lastPaused = player.paused;
    lastSpeaking = player.speaking;
    lastSpoken = player.spoken;
    lastTrackSelection = player.trackSelection;
    lastSpeaker = player.speakerEnabled;
    lastHeadphonesRequired = player.headphonesRequired;
    lastUpdateAvailable = player.updateAvailable;
    lastUpdateStatus = player.updateStatus;
    lastAdjusting = player.adjusting;
    lastSetting = player.setting;
    lastCap = player.maxVolume;
    lastVolume = player.listeningVolume();
    lastError = player.error;
    lastSelector = player.selector.visible();
    lastRoute = player.routes.selected();
    lastConnecting = connecting();
    lastScreen = player.screen;
    lastHome = player.home;
    lastSelected = player.selected;
    lastTrack = player.track;
    if (changed) {
      cancelScheduledRedraw();
      invalidate();
    }
  }

  private boolean screenAwake() {
    try {
      PowerManager power = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
      return getWindowVisibility() == VISIBLE && power != null && power.isScreenOn();
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  void setOutput(MediaRoute.Output next) {
    if (output == next) return;
    output = next;
    invalidate();
  }

  public void battery(int percent, boolean powered) {
    int next = Math.max(0, Math.min(100, percent));
    if (next != battery || powered != charging) {
      battery = next;
      charging = powered;
      invalidate();
    }
  }

  public void finishSplash() {
    splash = false;
    cancelScheduledRedraw();
    cache.remove("ui/startup.png");
    startupArt = null;
    titleSince = SystemClock.uptimeMillis();
    invalidate();
  }

  private Bitmap asset(String path) {
    if (path == null || path.length() == 0) return null;
    Bitmap found = cache.get(path);
    if (found != null) return found;
    if (path.startsWith(AudiobookLibrary.COVER_PREFIX)) {
      requestLocalCover(path);
      return null;
    }
    try {
      InputStream stream = getContext().getAssets().open(path);
      Bitmap b;
      try {
        b = BitmapFactory.decodeStream(stream);
      } finally {
        stream.close();
      }
      if (b != null) cache.put(path, b);
      return b;
    } catch (Exception e) {
      return null;
    }
  }

  /** Decode untrusted local book covers off-thread, bounded to a small bitmap. */
  private void requestLocalCover(final String path) {
    if (coverPending.contains(path) || coverMissing.contains(path)) return;
    if (coverWorker == null) coverWorker = Executors.newSingleThreadExecutor();
    coverPending.add(path);
    final int generation = coverGeneration;
    coverWorker.execute(new Runnable() {
      public void run() {
        Bitmap decoded = null;
        try {
          File file = AudiobookLibrary.coverFile(Environment.getExternalStorageDirectory(), path);
          if (file != null && file.length() > 0 && file.length() <= 20L * 1024 * 1024) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), bounds);
            if (bounds.outWidth > 0 && bounds.outHeight > 0
                && bounds.outWidth <= 100000 && bounds.outHeight <= 100000) {
              BitmapFactory.Options options = new BitmapFactory.Options();
              int sample = 1;
              while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > 256) sample *= 2;
              options.inSampleSize = sample;
              decoded = BitmapFactory.decodeFile(file.getPath(), options);
            }
          }
        } catch (Exception ignored) {
          // An unreadable or removed cover uses the book illustration.
        } catch (OutOfMemoryError ignored) {
          // Do not allow artwork to take down the player on a constrained Y1.
        }
        final Bitmap image = decoded;
        post(new Runnable() {
          public void run() {
            if (generation != coverGeneration) return;
            coverPending.remove(path);
            if (image == null) coverMissing.add(path);
            else cache.put(path, image);
            invalidate();
          }
        });
      }
    });
  }

  private void fill(Canvas c, int color, float l, float t, float r, float b) {
    p.setColor(color);
    p.setStyle(Paint.Style.FILL);
    c.drawRect(l, t, r, b, p);
  }

  private void rounded(Canvas c, float left, float top, float right, float bottom, float radius) {
    workRect.set(left, top, right, bottom);
    c.drawRoundRect(workRect, radius, radius, p);
  }

  private void text(
      Canvas c, String s, float x, float y, float size, int color, Paint.Align align) {
    p.setColor(color);
    p.setTypeface(heavy);
    p.setTextSize(size);
    p.setTextAlign(align);
    p.setStyle(Paint.Style.FILL);
    c.drawText(s == null ? "" : s, x, y, p);
  }

  private void ownerText(Canvas c, float x, float y, float size, float maxWidth, int color, Paint.Align align) {
    p.setTypeface(heavy);
    p.setTextSize(size);
    float width = p.measureText(Profile.NAME);
    text(c, Profile.NAME, x, y, width > maxWidth ? size * maxWidth / width : size, color, align);
  }

  private void line(Canvas c, float x1, float y1, float x2, float y2, int color, float width) {
    p.setColor(color);
    p.setStrokeWidth(width);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStyle(Paint.Style.STROKE);
    c.drawLine(x1, y1, x2, y2, p);
    p.setStyle(Paint.Style.FILL);
  }

  private void bitmap(Canvas c, Bitmap b, Rect source, RectF dest) {
    if (b == null) return;
    p.setColor(Color.WHITE);
    p.setAlpha(255);
    c.drawBitmap(b, source, dest, p);
  }

  private void category(Canvas c, int which, float x, float y, float size) {
    workRect.set(x, y, x + size, y + size);
    if (which == 0 && microphone != null) {
      bitmap(c, microphone, null, workRect);
      return;
    }
    if (skate == null) return;
    int w = skate.getWidth() / 3;
    int sprite = which == 3 ? 0 : which;
    sourceRect.set(sprite * w, 0, (sprite + 1) * w, skate.getHeight());
    bitmap(c, skate, sourceRect, workRect);
  }

  private boolean connecting() {
    return player.routes.reconnecting() || !player.routes.pending().isEmpty();
  }

  private void header(Canvas c, int color, String count) {
    boolean settings = !player.selector.visible()
        && (player.screen == Player.SETTINGS || player.screen == Player.BLUETOOTH);
    if (settings) {
      String title = player.screen == Player.BLUETOOTH && bluetooth != null
          ? bluetooth.title() : player.settings.title();
      boolean root = player.screen == Player.SETTINGS && player.settings.kind(0).equals("group");
      if (!root) chevron(c, 30, 27, -1, color);
      text(c, fit(title, root ? 200 : 330, 26), root ? 20 : 46, 35, 26, color, Paint.Align.LEFT);
      if (root) ownerText(c, 377, 33, 17, 144, color, Paint.Align.RIGHT);
    } else {
      ownerText(c, 24, 31, 23, player.screen == Player.PLAYBACK ? 200 : 250, color, Paint.Align.LEFT);
    }
    int icons = c.save();
    if (settings) c.translate(0, 5);
    // Keep a fixed slot beside the battery so connecting never moves the track count.
    if (count != null) {
      p.setTextSize(18);
      float width = p.measureText(count);
      text(c, count, 389, 31, width > 116 ? 18 * 116 / width : 18, color, Paint.Align.RIGHT);
    }
    if (player.screen == Player.PLAYBACK && player.speaking && !player.paused)
      drawSpeech(c, color);
    String selected = player.routes.selected();
    if (connecting()) {
      long now = SystemClock.uptimeMillis();
      int active = (int) ((now / 250) % 3);
      for (int i = 0; i < 3; i++) disc(c, 398 + 7*i, 22, i == active ? 3 : 1.7f, color);
      scheduleRedraw(250 - now % 250);
    } else if (selected.startsWith("aux")) {
      int save = c.save();
      c.translate(405, 22);
      c.rotate(45);
      line(c, 0, -11, 0, -8, color, 3);
      line(c, 0, -4, 0, 10, color, 3);
      rounded(c, -4.5f, -2, 4.5f, 7, 2);
      c.restoreToCount(save);
    } else if (selected.startsWith("bt:")) {
      int save = c.save();
      c.translate(405, 21.5f);
      c.scale(.5f, .5f);
      bluetoothGlyph(c, 0, 0, color);
      c.restoreToCount(save);
    } else {
      int save = c.save();
      c.translate(405, 22);
      c.scale(.7f, .7f);
      drawSpeaker(c, 0, 0, color, selected.equals("speaker"), DISCONNECTED);
      c.restoreToCount(save);
    }
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(2);
    p.setColor(color);
    rounded(c, 422, 15, 452, 28, 2);
    p.setStyle(Paint.Style.FILL);
    fill(c, color, 453, 19, 456, 24);
    float level = 425 + 24 * battery / 100f;
    fill(c, settings ? NAVY : CYAN, 425, 18, level, 25);
    if (charging) chargingBolt(c, color, settings, level);
    c.restoreToCount(icons);
  }

  private void chargingBolt(Canvas c, int color, boolean settings, float level) {
    Path bolt = workPath;
    bolt.reset();
    bolt.moveTo(437, 17);
    bolt.lineTo(441, 17);
    bolt.lineTo(438, 20.5f);
    bolt.lineTo(442, 20.5f);
    bolt.lineTo(434, 26);
    bolt.lineTo(436, 22.5f);
    bolt.lineTo(432, 22.5f);
    bolt.close();
    p.setColor(color);
    c.drawPath(bolt, p);
    // Contrast against the filled portion on Settings and dark screens.
    if (settings || color == Color.WHITE) {
      int save = c.save();
      c.clipRect(425, 18, level, 25);
      p.setColor(settings ? YELLOW : NAVY);
      c.drawPath(bolt, p);
      c.restoreToCount(save);
    }
  }

  private void title(
      Canvas c,
      String value,
      float center,
      float baseline,
      float size,
      float maxWidth,
      boolean oneLine) {
    if (value == null) value = "";
    p.setTypeface(heavy);
    p.setTextSize(size);
    p.setTextAlign(Paint.Align.LEFT);
    p.setColor(player.screen == Player.DETAIL ? Color.WHITE : ink());
    boolean titleChanged = !value.equals(titleKey) || oneLine != titleOneLine;
    if (titleChanged
        || size != titleSize
        || maxWidth != titleMax
        || titleReduced == animateMotion) {
      if (titleChanged) titleSince = SystemClock.uptimeMillis();
      titleKey = value;
      titleOneLine = oneLine;
      titleSize = size;
      titleMax = maxWidth;
      titleReduced = !animateMotion;
      titleWidth = p.measureText(value);
      titleFirst = null;
      titleSecond = null;
      if (titleWidth > maxWidth && !animateMotion) {
        titlePaint.set(p);
        int count = p.breakText(value, true, maxWidth, null);
        int split = value.lastIndexOf(' ', Math.max(0, count - 1));
        if (split < 1) split = Math.max(1, count);
        titleFirst = value.substring(0, split).trim();
        titleSecond =
            TextUtils.ellipsize(
                    value.substring(split).trim(), titlePaint, maxWidth, TextUtils.TruncateAt.END)
                .toString();
      } else if (titleWidth > maxWidth && !oneLine && value.indexOf(' ') >= 0) {
        int cut = 0;
        for (int i = 0; i < value.length(); i++)
          if (value.charAt(i) == ' ' && p.measureText(value.substring(0, i)) <= maxWidth) cut = i;
        if (cut > 0 && p.measureText(value.substring(cut + 1)) <= maxWidth) {
          titleFirst = value.substring(0, cut);
          titleSecond = value.substring(cut + 1);
        }
      }
    }
    float width = titleWidth;
    int save = c.save();
    p.getFontMetrics(titleMetrics);
    float firstBaseline = baseline - (titleFirst != null ? size * .48f : 0);
    float lastBaseline = baseline + (titleFirst != null ? size * (animateMotion ? .58f : .48f) : 0);
    c.clipRect(center - maxWidth / 2, firstBaseline + titleMetrics.top - 2,
        center + maxWidth / 2, lastBaseline + titleMetrics.bottom + 2);
    if (titleFirst != null) {
      c.drawText(titleFirst, center - p.measureText(titleFirst) / 2, baseline - size * .48f, p);
      c.drawText(
          titleSecond,
          center - p.measureText(titleSecond) / 2,
          baseline + size * (animateMotion ? .58f : .48f),
          p);
    } else if (width <= maxWidth) {
      c.drawText(value, center - width / 2, baseline, p);
    } else marquee(c, value, center - maxWidth / 2, baseline, width - maxWidth);
    c.restoreToCount(save);
  }

  private void marquee(Canvas c, String value, float x, float baseline, float excess) {
    long elapsed = SystemClock.uptimeMillis() - titleSince;
    long travel = (long) (excess / 32f * 1000);
    long total = 2600 + travel + 300;
    long phase = elapsed % Math.max(total, 1);
    float shift = phase < 1300 ? 0 : phase < 1300 + travel ? (phase - 1300) * .032f : excess;
    p.setAlpha(phase > total - 300 ? (int) (255f * (total - phase) / 300f) : 255);
    c.drawText(value, x - shift, baseline, p);
    p.setAlpha(255);
    if (phase < 1300) scheduleRedraw(1300 - phase);
    else if (phase < 1300 + travel || phase > total - 300) scheduleRedraw(40);
    else scheduleRedraw(Math.max(1, total - 300 - phase));
  }

  private int background() {
    if (player.screen == Player.SETTINGS || player.screen == Player.BLUETOOTH) return YELLOW;
    return player.home == 1 ? CORAL : player.home == 2 ? INDIGO : player.home == 3 ? TURQUOISE : YELLOW;
  }

  private int ink() {
    return background() == INDIGO ? Color.WHITE : NAVY;
  }

  private void cover(Canvas c, Library.Cover item, float x, float y, float size, boolean selected) {
    coverArt(c, item, item == null ? null : item.art, x, y, size, selected);
  }

  private void coverArt(
      Canvas c,
      Library.Cover item,
      String artPath,
      float x,
      float y,
      float size,
      boolean selected) {
    if (item == null) return;
    Bitmap art = asset(artPath);
    int save = c.save();
    c.translate(x + size / 2, y + size / 2);
    if (selected) c.rotate(-2);
    c.translate(-size / 2, -size / 2);
    fill(c, INK, 6, 7, size + 6, size + 7);
    fill(c, CYAN, 3, 3, size + 3, size + 3);
    fill(c, INK, 0, 0, size, size);
    fill(c, CREAM, 3, 3, size - 3, size - 3);
    if (art != null) {
      workRect.set(7, 7, size - 7, size - 7);
      bitmap(c, art, null, workRect);
    }
    else if ("mix".equals(item.kind)) {
      drawMix(c, size);
    } else category(c, 3, 7, 7, size - 14);
    if (selected) {
      spark(c, -9, 6, 0xffef554c);
      spark(c, size + 2, size - 25, CYAN);
    }
    c.restoreToCount(save);
  }

  private void drawMix(Canvas c, float size) {
    fill(c, YELLOW, 7, 7, size - 7, size - 7);
    int save = c.save();
    c.scale(size / 200f, size / 200f);
    Path note = workPath;
    note.reset();
    note.moveTo(79, 49);
    note.lineTo(151, 34);
    note.lineTo(151, 116);
    note.cubicTo(151, 146, 111, 148, 104, 132);
    note.cubicTo(97, 113, 120, 103, 137, 110);
    note.lineTo(137, 52);
    note.lineTo(92, 62);
    note.lineTo(92, 132);
    note.cubicTo(92, 161, 50, 166, 41, 147);
    note.cubicTo(34, 129, 57, 119, 78, 125);
    note.close();
    p.setColor(INK);
    p.setStrokeWidth(6);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeJoin(Paint.Join.ROUND);
    c.drawPath(note, p);
    p.setStyle(Paint.Style.FILL);
    p.setColor(0xff3351c4);
    c.drawPath(note, p);
    line(c, 113, 160, 153, 181, INK, 4);
    line(c, 113, 181, 153, 160, INK, 4);
    line(c, 146, 155, 153, 160, INK, 4);
    line(c, 146, 165, 153, 160, INK, 4);
    line(c, 146, 176, 153, 181, INK, 4);
    line(c, 146, 186, 153, 181, INK, 4);
    c.restoreToCount(save);
  }

  private void spark(Canvas c, float x, float y, int color) {
    Path path = workPath;
    path.reset();
    path.moveTo(x + 8, y);
    path.lineTo(x + 16, y);
    path.lineTo(x + 10, y + 10);
    path.lineTo(x + 16, y + 10);
    path.lineTo(x, y + 25);
    path.lineTo(x + 5, y + 13);
    path.lineTo(x, y + 13);
    path.close();
    p.setColor(INK);
    p.setStrokeWidth(3);
    p.setStyle(Paint.Style.STROKE);
    c.drawPath(path, p);
    p.setColor(color);
    p.setStyle(Paint.Style.FILL);
    c.drawPath(path, p);
  }

  private Library.Cover at(int i) {
    if (player.shelf == null || player.shelf.size() == 0) return null;
    int n = player.shelf.size();
    return player.shelf.get((i % n + n) % n);
  }

  private float animationRemaining() {
    if (!animateMotion) return 0;
    float value = Math.max(0, 1f - (SystemClock.uptimeMillis() - movedAt) / 190f);
    if (value > 0) scheduleRedraw(16);
    return value * value * (3 - 2 * value);
  }

  private void disc(Canvas c, float x, float y, float radius, int color) {
    p.setStyle(Paint.Style.FILL);
    p.setColor(color);
    c.drawCircle(x, y, radius, p);
  }

  private void shell(Canvas c, float x, float y, float width, float height, float radius, int color) {
    p.setStyle(Paint.Style.FILL);
    p.setColor(NAVY);
    rounded(c, x - 3, y - 3, x + width + 3, y + height + 3, radius + 3);
    p.setColor(color);
    rounded(c, x + 3, y + 3, x + width - 3, y + height - 3, radius - 3);
  }

  // Draw each accessory in the same 160-unit square on Home, prompts and the carousel.
  private void outputPicture(Canvas c, String art, float x, float y, float size) {
    if (art.equals("headphones-wired")) {
      // Use the prefiltered row size so fine hatching doesn't break up.
      Bitmap image = illustration(size <= 45 ? "ui/headphones-wired-small.png" : "ui/headphones-wired.png");
      float left = Math.round(x - size / 2), top = Math.round(y - size / 2);
      workRect.set(left, top, left + size, top + size);
      bitmap(c, image, null, workRect);
      return;
    }
    int save = c.save();
    c.translate(x, y);
    c.scale(size / 160, size / 160);
    if (art.equals("aux")) {
      p.setColor(NAVY);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(12);
      workRect.set(-42, -20, 42, 62);
      c.drawArc(workRect, 0, 180, false, p);
      for (int side : new int[]{-42, 42}) {
        shell(c, side - 9, -63, 18, 55, 9, YELLOW);
        for (int i = 0; i < 2; i++) line(c, side - 8, -49 + i*10, side + 8, -49 + i*10, NAVY, 4);
        shell(c, side - 17, -24, 34, 48, 10, side < 0 ? CORAL : CYAN);
        line(c, side - 7, -14, side - 7, 9, CREAM, 5);
      }
    } else if (art.equals("player")) {
      shell(c, -60, -66, 95, 134, 14, CREAM);
      shell(c, -50, -55, 75, 56, 8, CYAN);
      disc(c, -12, 33, 24, NAVY);
      disc(c, -12, 33, 10, YELLOW);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(7);
      for (int r = 20; r <= 40; r += 20) {
        workRect.set(34-r, -24-r, 34+r, -24+r);
        c.drawArc(workRect, -52, 104, false, p);
      }
    } else if (art.equals("car")) {
      shell(c, -46, -47, 92, 65, 25, CYAN);
      line(c, 0, -46, 0, -6, NAVY, 6);
      for (int side : new int[]{-44, 44}) disc(c, side, 35, 19, NAVY);
      shell(c, -70, -8, 140, 46, 19, CORAL);
      for (int side : new int[]{-45, 45}) disc(c, side, 14, 11, YELLOW);
      line(c, -15, 17, 15, 17, NAVY, 6);
    } else if (art.equals("earbuds")) {
      for (int side : new int[]{-1, 1}) {
        shell(c, side*43-11, -25, 22, 88, 11, CREAM);
        shell(c, side*38-29, -58, 58, 53, 24, CREAM);
        disc(c, side*24, -32, 12, NAVY);
        disc(c, side*43, 44, 6, side < 0 ? CYAN : CORAL);
      }
    } else if (art.equals("speaker")) {
      shell(c, -48, -68, 96, 136, 17, CYAN);
      disc(c, 0, -37, 16, NAVY);
      disc(c, 0, -37, 7, CREAM);
      disc(c, 0, 20, 35, NAVY);
      disc(c, 0, 20, 25, INDIGO);
      disc(c, 0, 20, 13, YELLOW);
    } else if (art.equals("skip")) {
      c.scale(4, 4);
      drawSpeaker(c, 0, 0, NAVY, false);
    } else {
      c.translate(-240, -118);
      blockedHeadphones(c);
    }
    c.restoreToCount(save);
  }

  private void outputSelector(Canvas c) {
    OutputSelector selector = player.selector;
    String key = selector.choice();
    text(c, selector.heading(), 240, 70, 23, NAVY, Paint.Align.CENTER);
    java.util.List<String> items = selector.items();
    if (selector.seconds() > 0) {
      for (int i = 0; i < 2; i++) {
        String item = items.get(i);
        int x = 129 + 222 * i;
        if (item.equals(key)) shell(c, x-102, 88, 204, 190, 22, YELLOW);
        outputPicture(c, selector.routeArt(item), x, 166, 145);
        String label = selector.label(item);
        p.setTypeface(heavy);
        p.setTextSize(22);
        float size = Math.max(16, Math.min(22, 22 * 185 / p.measureText(label)));
        text(c, fit(label, 185, size), x, 261, size, NAVY, Paint.Align.CENTER);
      }
      text(c, "Keep playing · " + selector.seconds() + "s", 129, 316, 18, NAVY, Paint.Align.CENTER);
      text(c, "Switch", 351, 316, 18, NAVY, Paint.Align.CENTER);
      return;
    }
    int index = items.indexOf(key);
    if (!selector.single() && index >= 0) {
      for (int side : new int[]{-1, 1}) {
        String adjacent = items.get((index + side + items.size()) % items.size());
        outputPicture(c, selector.routeArt(adjacent), 240 + side*228, 164, 108);
        int x = 240 + side*147;
        line(c, x, 164, x - side*10, 152, NAVY, 5);
        line(c, x, 164, x - side*10, 176, NAVY, 5);
      }
    }
    disc(c, 240, 164, 82, YELLOW);
    outputPicture(c, selector.routeArt(key), 240, 164, 166);
    text(c, fit(selector.label(key), 438, 31), 240, 280, 31, NAVY, Paint.Align.CENTER);
    text(c, selector.status(), 240, 311, 21, NAVY, Paint.Align.CENTER);
    text(c, selector.hint(), 240, 342, 17, INDIGO, Paint.Align.CENTER);
  }

  private void home(Canvas c) {
    int selected = Math.max(0, Math.min(4, player.home));
    float t = selectionMotion ? animationRemaining() : 0;
    for (int relative = -1; relative <= 1; relative++) {
      int which = (selected + relative + 5) % 5;
      float position = relative + direction * t;
      float amount = Math.max(0, 1 - Math.abs(position));
      float size = 135 + 75 * amount;
      float center = 240 + position * 245;
      if (which == 4) outputPicture(c, "headphones", center, 155, size);
      else category(c, which, center - size / 2, 92 - 43 * amount, size);
    }
    title(c, HOME_NAMES[selected], 240, 294, 38, 410, false);
    for (int i = 0; i < 5; i++) {
      p.setColor(ink());
      p.setStyle(i == selected ? Paint.Style.FILL : Paint.Style.STROKE);
      p.setStrokeWidth(1.5f);
      c.drawCircle(192 + i * 24, 337, 4, p);
    }
    p.setStyle(Paint.Style.FILL);
  }

  private void shelf(Canvas c) {
    int n = player.shelf == null ? 0 : player.shelf.size();
    if (n == 0) {
      title(c, "Nothing here yet", 240, 240, 32, 400, false);
      return;
    }
    float t = selectionMotion ? animationRemaining() : 0;
    for (int relative = -1; relative <= 1; relative++) {
      int i = player.selected + relative;
      if (n == 1 && relative != 0) continue;
      float position = relative + direction * t;
      float amount = Math.max(0, 1 - Math.abs(position));
      float size = 110 + 56 * amount;
      float center = 240 + position * 245;
      cover(c, at(i), center - size / 2, 86 - 32 * amount, size, amount > .9f);
    }
    title(c, at(player.selected).title, 240, 275, 34, 420, false);
    text(c, (player.selected + 1) + " / " + n, 240, 344, 20, ink(), Paint.Align.CENTER);
  }

  private void detail(Canvas c) {
    Library.Cover album = player.detailCover;
    if (album == null) return;
    cover(c, album, 24, 48, 68, false);
    if (cachedDetail != album || cachedDetailLabels == null
        || cachedDetailLabels.length != album.tracks.size() + 1) {
      cachedDetail = album;
      cachedDetailHeading = TextUtils.ellipsize(album.title, titlePaintFor(24), 340, TextUtils.TruncateAt.END).toString();
      cachedDetailLabels = new String[album.tracks.size() + 1];
      cachedDetailShort = new String[cachedDetailLabels.length];
      cachedDetailWidths = new float[cachedDetailLabels.length];
      cachedDetailLabels[0] = album.kind.equals("album") ? "Play all" : "Play / Resume";
      for (int i = 1; i < cachedDetailLabels.length; i++)
        cachedDetailLabels[i] = i + ". " + album.tracks.get(i - 1).title;
      for (int i = 0; i < cachedDetailLabels.length; i++) {
        TextPaint paint = titlePaintFor(22);
        cachedDetailWidths[i] = paint.measureText(cachedDetailLabels[i]);
        cachedDetailShort[i] = TextUtils.ellipsize(cachedDetailLabels[i], paint, 390, TextUtils.TruncateAt.END).toString();
      }
    }
    text(c, cachedDetailHeading, 110, 88, 24, NAVY, Paint.Align.LEFT);
    int count = album.tracks.size() + 1;
    int first = Math.max(0, Math.min(player.detailSelected - 2, Math.max(0, count - 4)));
    for (int row = 0; row < 4 && first + row < count; row++) {
      int index = first + row;
      float top = 126 + row * 54;
      boolean selected = index == player.detailSelected;
      if (selected) {
        p.setColor(NAVY); p.setStyle(Paint.Style.FILL);
        rounded(c, 20, top, 460, top + 49, 9);
        p.setColor(CYAN); workPath.reset(); workPath.moveTo(33, top + 13);
        workPath.lineTo(33, top + 36); workPath.lineTo(50, top + 24.5f);
        workPath.close(); c.drawPath(workPath, p);
      }
      String label = cachedDetailLabels[index];
      if (selected) {
        detailTitle(c, label, 59, top + 33, 390);
      } else {
        text(c, cachedDetailShort[index], 59, top + 33, 22, NAVY, Paint.Align.LEFT);
      }
    }
  }

  private void detailTitle(Canvas c, String value, float x, float baseline, float width) {
    p.setTypeface(heavy);
    p.setTextSize(22);
    p.setTextAlign(Paint.Align.LEFT);
    p.setColor(Color.WHITE);
    if (!value.equals(titleKey)) {
      titleKey = value;
      titleSince = SystemClock.uptimeMillis();
    }
    float measured = cachedDetailWidths[player.detailSelected];
    int save = c.save();
    c.clipRect(x, baseline - 28, x + width, baseline + 8);
    if (measured <= width) c.drawText(value, x, baseline, p);
    else if (animateMotion) marquee(c, value, x, baseline, measured - width);
    else c.drawText(cachedDetailShort[player.detailSelected], x, baseline, p);
    c.restoreToCount(save);
  }

  private TextPaint titlePaintFor(float size) {
    titlePaint.setTypeface(heavy);
    titlePaint.setTextSize(size);
    return titlePaint;
  }

  private void transport(Canvas c, float x, float y, int type) {
    int save = c.save();
    c.translate(x, y);
    p.setColor(INK);
    p.setStrokeWidth(3);
    p.setStyle(Paint.Style.STROKE);
    if (type == 0 || type == 2) {
      float flip = type == 0 ? -1 : 1;
      c.scale(flip, 1);
      Path a = workPath;
      a.reset();
      a.moveTo(-10, -12);
      a.lineTo(5, 0);
      a.lineTo(-10, 12);
      a.close();
      p.setColor(Color.WHITE);
      p.setStrokeWidth(6);
      c.drawPath(a, p);
      p.setColor(INK);
      p.setStrokeWidth(3);
      c.drawPath(a, p);
      p.setStyle(Paint.Style.FILL);
      p.setColor(CYAN);
      c.drawPath(a, p);
      line(c, 10, -12, 10, 12, Color.WHITE, 7);
      line(c, 10, -12, 10, 12, INK, 4);
    } else if (player.paused) {
      Path a = workPath;
      a.reset();
      a.moveTo(-8, -15);
      a.lineTo(12, 0);
      a.lineTo(-8, 15);
      a.close();
      p.setColor(Color.WHITE);
      p.setStrokeWidth(6);
      c.drawPath(a, p);
      p.setColor(INK);
      p.setStrokeWidth(3);
      c.drawPath(a, p);
      p.setStyle(Paint.Style.FILL);
      p.setColor(CYAN);
      c.drawPath(a, p);
    } else {
      p.setStyle(Paint.Style.FILL);
      fill(c, Color.WHITE, -14, -19, 0, 19);
      fill(c, Color.WHITE, 1, -19, 15, 19);
      fill(c, INK, -12, -17, -2, 17);
      fill(c, INK, 3, -17, 13, 17);
      fill(c, YELLOW, -9, -14, -5, 14);
      fill(c, YELLOW, 6, -14, 10, 14);
    }
    p.setStyle(Paint.Style.FILL);
    c.restoreToCount(save);
  }

  private Library.Track currentTrack(Library.Cover item) {
    if (item.tracks == null || item.tracks.isEmpty()) return null;
    return item.tracks.get(Math.max(0, Math.min(player.track, item.tracks.size() - 1)));
  }

  private void playbackCover(Canvas c, Library.Cover item, float top, float size) {
    Library.Track track = currentTrack(item);
    String art = "mix".equals(item.kind) && track != null && track.albumArt != null
        ? track.albumArt : item.art;
    coverArt(c, item, art, 240 - size / 2, top, size, true);
  }

  private void playback(Canvas c) {
    Library.Cover item = player.active;
    if (item == null) return;
    Library.Track track = currentTrack(item);
    String name = track == null ? "" : track.title;
    playbackCover(c, item, 52, 126);
    String mute = player.muteReason();
    if (mute != null && player.error == null) {
      drawSpeaker(c, 391, 100, ink(), false);
      text(c, mute, 391, 138, 18, ink(), Paint.Align.CENTER);
    }
    int titleSave = c.save();
    if (trackMotion) c.translate(direction * animationRemaining() * 20, 0);
    title(c, player.error != null ? player.error : name, 240, 232, 29, 410, true);
    c.restoreToCount(titleSave);
    fill(c, 0x55352c4b, 74, 257, 406, 262);
    float progress =
        player.durationMs > 0
            ? Math.max(0, Math.min(1, player.positionMs / (float) player.durationMs))
            : 0;
    fill(c, ink(), 74, 257, 74 + 332 * progress, 262);
    transport(c, 165, 310, 0);
    transport(c, 240, 310, 1);
    transport(c, 315, 310, 2);
  }

  private Bitmap illustration(String path) {
    Bitmap found = cache.get(path);
    if (found != null) return found;
    try {
      BitmapFactory.Options bounds = new BitmapFactory.Options();
      bounds.inJustDecodeBounds = true;
      InputStream first = getContext().getAssets().open(path);
      try { BitmapFactory.decodeStream(first, null, bounds); } finally { first.close(); }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0
          || bounds.outWidth > 10000 || bounds.outHeight > 10000) return null;
      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inSampleSize = 1;
      while (Math.max(bounds.outWidth / options.inSampleSize, bounds.outHeight / options.inSampleSize) > 256)
        options.inSampleSize *= 2;
      InputStream second = getContext().getAssets().open(path);
      Bitmap image;
      try { image = BitmapFactory.decodeStream(second, null, options); } finally { second.close(); }
      if (image != null) cache.put(path, image);
      return image;
    } catch (Exception unavailable) { return null; }
    catch (OutOfMemoryError unavailable) { return null; }
  }

  private void connectionWarning(Canvas c) {
    Bitmap base = illustration("ui/headphones-blocked.png");
    if (base != null) {
      float scale = Math.min(190f / base.getWidth(), 190f / base.getHeight());
      float width = base.getWidth() * scale, height = base.getHeight() * scale;
      workRect.set(240 - width / 2, 135 - height / 2, 240 + width / 2, 135 + height / 2);
      bitmap(c, base, null, workRect);
    } else {
      int save = c.save(); c.translate(-6, 16); c.scale(1.15f, 1.15f, 240, 118);
      blockedHeadphones(c); c.restoreToCount(save);
    }
    text(c, "Connect headphones", 240, 263, 30, ink(), Paint.Align.CENTER);
    text(c, "or speakers", 240, 299, 30, ink(), Paint.Align.CENTER);
  }

  private void blockedScreen(Canvas c) {
    Library.Cover item = player.active;
    if (player.routes.managed() && item != null) {
      playbackCover(c, item, 65, 160);
      text(c, "Choose audio output", 240, 287, 30, ink(), Paint.Align.CENTER);
    } else {
      connectionWarning(c);
    }
    // Visible menu/back cue, independent of text literacy.
    line(c, 48, 325, 80, 325, ink(), 5);
    line(c, 48, 325, 60, 314, ink(), 5);
    line(c, 48, 325, 60, 336, ink(), 5);
  }

  private void batteryWarning(Canvas c) {
    Bitmap image = illustration("ui/big-bolt.png");
    if (image != null) {
      float scale = Math.min(190f / image.getWidth(), 190f / image.getHeight());
      float width = image.getWidth() * scale, height = image.getHeight() * scale;
      workRect.set(240 - width / 2, 140 - height / 2, 240 + width / 2, 140 + height / 2);
      bitmap(c, image, null, workRect);
    } else {
      workPath.reset(); workPath.moveTo(237, 52); workPath.lineTo(192, 145);
      workPath.lineTo(230, 145); workPath.lineTo(215, 227); workPath.lineTo(288, 122);
      workPath.lineTo(250, 122); workPath.lineTo(270, 52); workPath.close();
      p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7); p.setColor(NAVY); c.drawPath(workPath, p);
      p.setStyle(Paint.Style.FILL); p.setColor(YELLOW); c.drawPath(workPath, p);
    }
    text(c, player.batteryWarningLevel + "%", 240, 300, 54, NAVY, Paint.Align.CENTER);
  }

  /** Large hand-inked headphone graphic replaces the cover while playback is blocked. */
  private void blockedHeadphones(Canvas c) {
    int save = c.save();
    c.translate(162, 48);
    p.setStrokeJoin(Paint.Join.ROUND);
    p.setStrokeCap(Paint.Cap.ROUND);
    // Offset ink shadow and a thick, padded royal-blue band.
    workPath.reset();
    workPath.moveTo(18, 94);
    workPath.cubicTo(10, 36, 37, 5, 78, 5);
    workPath.cubicTo(120, 5, 146, 36, 138, 94);
    workPath.lineTo(116, 94);
    workPath.cubicTo(121, 51, 105, 29, 78, 29);
    workPath.cubicTo(51, 29, 35, 51, 40, 94);
    workPath.close();
    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7); p.setColor(NAVY);
    c.drawPath(workPath, p);
    p.setStyle(Paint.Style.FILL); p.setColor(0xff3351c4); c.drawPath(workPath, p);
    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setColor(CREAM);
    workRect.set(36, 13, 120, 99);
    c.drawArc(workRect, 205, 105, false, p);
    // Broad ear pads with cyan shells and warm-white highlights.
    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7); p.setColor(NAVY);
    workRect.set(10, 73, 47, 134); c.drawRoundRect(workRect, 13, 13, p);
    workRect.set(109, 73, 146, 134); c.drawRoundRect(workRect, 13, 13, p);
    p.setStyle(Paint.Style.FILL); p.setColor(CYAN);
    workRect.set(10, 73, 47, 134); c.drawRoundRect(workRect, 13, 13, p);
    workRect.set(109, 73, 146, 134); c.drawRoundRect(workRect, 13, 13, p);
    line(c, 20, 85, 20, 116, CREAM, 5);
    line(c, 136, 85, 136, 116, CREAM, 5);
    // Distinct yellow lightning spark between the cups.
    workPath.reset(); workPath.moveTo(82, 70); workPath.lineTo(67, 100);
    workPath.lineTo(78, 100); workPath.lineTo(72, 130); workPath.lineTo(99, 93);
    workPath.lineTo(87, 93); workPath.lineTo(94, 70); workPath.close();
    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6); p.setColor(NAVY); c.drawPath(workPath, p);
    p.setStyle(Paint.Style.FILL); p.setColor(YELLOW); c.drawPath(workPath, p);
    c.restoreToCount(save);
  }

  private void drawSpeech(Canvas c, int color) {
    Path bubble = workPath;
    bubble.reset();
    bubble.moveTo(240, 11);
    bubble.lineTo(256, 11);
    bubble.quadTo(261, 11, 261, 16);
    bubble.lineTo(261, 24);
    bubble.quadTo(261, 29, 256, 29);
    bubble.lineTo(248, 29);
    bubble.lineTo(242, 34);
    bubble.lineTo(242, 29);
    bubble.lineTo(240, 29);
    bubble.quadTo(235, 29, 235, 24);
    bubble.lineTo(235, 16);
    bubble.quadTo(235, 11, 240, 11);
    bubble.close();
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(2.5f);
    p.setColor(color);
    c.drawPath(bubble, p);
    for (int x = 242; x <= 254; x += 6) disc(c, x, 20, 1.8f, color);
  }

  private void drawSpeaker(Canvas c, float x, float y, int color, boolean on) {
    drawSpeaker(c, x, y, color, on, color);
  }

  private void drawSpeaker(Canvas c, float x, float y, int color, boolean on, int crossColor) {
    Path path = workPath;
    path.reset();
    path.moveTo(x - 12, y - 5);
    path.lineTo(x - 6, y - 5);
    path.lineTo(x + 2, y - 12);
    path.lineTo(x + 2, y + 12);
    path.lineTo(x - 6, y + 5);
    path.lineTo(x - 12, y + 5);
    path.close();
    p.setColor(color);
    p.setStyle(Paint.Style.FILL);
    c.drawPath(path, p);
    if (on) {
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(3);
      workRect.set(x - 2, y - 12, x + 15, y + 12);
      c.drawArc(workRect, -50, 100, false, p);
      p.setStyle(Paint.Style.FILL);
    } else {
      line(c, x + 5, y - 7, x + 15, y + 7, crossColor, 3);
      line(c, x + 15, y - 7, x + 5, y + 7, crossColor, 3);
    }
  }

  private void bluetoothGlyph(Canvas c, float x, float y, int color) {
    line(c,x,y-18,x,y+18,color,3);
    line(c,x,y-18,x+11,y-9,color,3);
    line(c,x+11,y-9,x-10,y+10,color,3);
    line(c,x-10,y-10,x+11,y+9,color,3);
    line(c,x+11,y+9,x,y+18,color,3);
  }

  private String fit(String value, float width, float size) {
    p.setTypeface(heavy);p.setTextSize(size);titlePaint.set(p);
    return TextUtils.ellipsize(value == null ? "" : value,titlePaint,width,TextUtils.TruncateAt.END).toString();
  }

  private void chevron(Canvas c, float x, float y, int direction, int color) {
    line(c, x - 3 * direction, y - 6, x + 3 * direction, y, color, 2.5f);
    line(c, x + 3 * direction, y, x - 3 * direction, y + 6, color, 2.5f);
  }

  private void outline(int color) {
    p.setColor(color);
    p.setStrokeWidth(2.5f);
    p.setStrokeJoin(Paint.Join.ROUND);
    p.setStyle(Paint.Style.STROKE);
  }

  // Each glyph fits a 24px square around the local origin.
  private void settingsIcon(Canvas c, String label, int color) {
    outline(color);
    switch (label) {
      case "My devices":
      case "Audio output":
      case "Picture":
      case "Illustration":
        workRect.set(-10, -10, 10, 10);
        c.drawArc(workRect, 180, 180, false, p);
        rounded(c, -10, 0, -5, 9, 1);
        rounded(c, 5, 0, 10, 9, 1);
        break;
      case "Bluetooth":
        c.scale(.68f, .68f);
        bluetoothGlyph(c, 0, 0, color);
        break;
      case "Parental controls":
        workRect.set(-6, -11, 6, 5);
        c.drawArc(workRect, 180, 180, false, p);
        rounded(c, -9, -3, 9, 10, 2);
        line(c, 0, 2, 0, 5, color, 2.5f);
        break;
      case "System":
      case "System settings":
      case "Android settings":
        rounded(c, -8, -11, 8, 11, 2);
        rounded(c, -4, -7, 4, -4, 1);
        c.drawCircle(0, 4, 3, p);
        break;
      case "Volume":
        for (int i = -1; i <= 1; i++) {
          float x = 8 * i, knob = i == 0 ? -4 : 3;
          line(c, x, -10, x, 10, color, 2.5f);
          line(c, x - 2, knob, x + 2, knob, color, 3);
        }
        break;
      case "Volume limits":
      case "Default":
        line(c, -10, -9, 10, -9, color, 2.5f);
        for (int i = -1; i <= 1; i++)
          line(c, 8 * i, 9, 8 * i, 1 - 4 * i, color, 2.5f);
        break;
      case "Allow built-in speaker":
      case "Built-in speaker":
        c.scale(.8f, .8f);
        drawSpeaker(c, -1.5f, 0, color, true);
        break;
      case "Spoken titles":
        workPath.reset();
        workPath.moveTo(-10, -9); workPath.lineTo(10, -9);
        workPath.lineTo(10, 5); workPath.lineTo(0, 5);
        workPath.lineTo(-6, 10); workPath.lineTo(-6, 5);
        workPath.lineTo(-10, 5); workPath.close();
        c.drawPath(workPath, p);
        for (int i = -1; i <= 1; i++) line(c, i * 5, -3, i * 5, 0, color, 2);
        break;
      case "Track selection":
        for (int i = -1; i <= 1; i++) {
          line(c, -10, i * 8, -8, i * 8, color, 2.5f);
          line(c, -3, i * 8, 10, i * 8, color, 2.5f);
        }
        break;
      case "Update player":
        line(c, -7, -3, 0, -10, color, 2.5f);
        line(c, 0, -10, 7, -3, color, 2.5f);
        line(c, 0, -10, 0, 4, color, 2.5f);
        line(c, -10, 9, 10, 9, color, 2.5f);
        break;
      case "Saved devices":
        rounded(c, -10, -6, 10, 10, 1);
        line(c, -7, -10, 7, -10, color, 2.5f);
        line(c, -5, 0, 5, 0, color, 2.5f);
        line(c, -5, 5, 1, 5, color, 2.5f);
        break;
      case "Sound check":
        line(c, -11, 0, -7, 0, color, 2.5f);
        line(c, -7, 0, -4, -9, color, 2.5f);
        line(c, -4, -9, 0, 9, color, 2.5f);
        line(c, 0, 9, 5, -6, color, 2.5f);
        line(c, 5, -6, 8, 0, color, 2.5f);
        line(c, 8, 0, 11, 0, color, 2.5f);
        break;
      case "Use default":
      case "Restart Bluetooth":
        workRect.set(-9, -9, 9, 9);
        c.drawArc(workRect, 210, 292, false, p);
        line(c, -10, -10, -10, -2, color, 2.5f);
        line(c, -10, -2, -3, -2, color, 2.5f);
        break;
      case "Forget":
      case "Forget device":
        rounded(c, -7, -6, 7, 10, 1);
        rounded(c, -4, -10, 4, -6, 1);
        line(c, -10, -6, 10, -6, color, 2.5f);
        line(c, -2, -2, -2, 6, color, 2);
        line(c, 2, -2, 2, 6, color, 2);
        break;
      case "Name":
        c.rotate(-45);
        rounded(c, -7, -10, 7, 10, 2);
        disc(c, 0, -5, 1.7f, color);
        break;
      case "AUX":
      case "Connection":
      case "Also uses cable":
        workRect.set(-8, -6, 8, 10);
        c.drawArc(workRect, 0, 180, false, p);
        rounded(c, -10, -6, -6, 2, 1);
        rounded(c, 6, -6, 10, 2, 1);
        line(c, -8, -10, -8, -6, color, 2.5f);
        line(c, 8, -10, 8, -6, color, 2.5f);
        break;
      case "Both":
        for (int side = -1; side <= 1; side += 2) {
          line(c, -9, 5 * side, 9, 5 * side, color, 2.5f);
          chevron(c, side * 7, side * 5, side, color);
        }
        break;
      case "Cancel":
        line(c, -7, -7, 7, 7, color, 2.5f);
        line(c, -7, 7, 7, -7, color, 2.5f);
        break;
      case "Connect":
      case "Disconnect":
        c.scale(.68f, .68f);
        bluetoothGlyph(c, 0, 0, color);
        break;
      case "Done":
        check(c, 0, 0, color);
        break;
      case "Pair":
      case "Pair a device":
        line(c, 0, -10, 0, 10, color, 2.5f);
        line(c, -10, 0, 10, 0, color, 2.5f);
        break;
    }
    p.setStyle(Paint.Style.FILL);
  }

  private void check(Canvas c, float x, float y, int color) {
    line(c, x - 6, y, x - 2, y + 4, color, 3);
    line(c, x - 2, y + 4, x + 6, y - 5, color, 3);
  }

  private static final int[] TILES = {0xff61dbef, 0xffff8569, CREAM, 0xffaaa3ff};

  private void rowIcon(Canvas c, float y, String label, String art, boolean group, int i, int color) {
    int save = c.save();
    if (group) {
      c.translate(49, y);
      c.rotate(-4);
      p.setColor(NAVY);
      rounded(c, -23, -23, 23, 23, 12);
      p.setColor(TILES[i]);
      rounded(c, -21, -21, 21, 21, 10);
      c.scale(1.12f, 1.12f);
      settingsIcon(c, label, NAVY);
    } else if (!art.isEmpty()) {
      if (color == Color.WHITE) disc(c, 48, y, 25, CREAM);
      outputPicture(c, art, 48, y, 45);
    } else {
      c.translate(40, y);
      settingsIcon(c, label, color);
    }
    c.restoreToCount(save);
  }

  private void toggle(Canvas c, float y, boolean on, int color) {
    p.setColor(color);
    rounded(c, 410, y - 12, 454, y + 12, 12);
    p.setColor(on ? 0xff47d7ed : color == Color.WHITE ? NAVY : YELLOW);
    rounded(c, 412, y - 10, 452, y + 10, 10);
    disc(c, on ? 442 : 422, y, 6.5f, on ? NAVY : color);
  }

  private String bluetoothKind(int i, String value) {
    if (bluetooth.heading(i)) return "heading";
    switch (bluetooth.key(i)) {
      case "power":
        if (value.equals("On")) return "open";
        return value.equals("Off") ? "toggle" : "action";
      case "restart": return "action";
      case "cable": return value.equals("Yes") || value.equals("No") ? "toggle" : "action";
      case "name": case "art": return "edit";
      case "cancel": case "confirm": case "pair": case "connect": case "disconnect": return "action";
      default: return "open";
    }
  }

  // The list viewport holds four and a half rows. Pin both ends and clip only
  // neighboring rows, never the focused value or its selection background.
  private void settingsList(Canvas c, boolean radio) {
    int count = radio ? bluetooth.count() : player.settings.count();
    int selected = radio ? bluetooth.selected() : player.setting;
    boolean group = !radio && count > 0 && player.settings.kind(0).equals("group");
    int height = group ? 74 : 68;
    int offset = Math.max(0, Math.min((selected - 2) * height, count * height - 306));
    int save = c.save();
    c.clipRect(0, 54, 480, 360);
    for (int i = offset / height; i < count && i * height < offset + 306; i++) {
      float y = 54 + i * height - offset;
      boolean focused = i == selected;
      int color = focused ? Color.WHITE : NAVY;
      String label = radio ? bluetooth.label(i) : player.settings.label(i);
      String value = radio ? bluetooth.detail(i) : player.settings.value(i);
      String art = radio ? bluetooth.art(i) : player.settings.art(i);
      String kind = radio ? bluetoothKind(i, value) : player.settings.kind(i);
      if (focused) {
        p.setColor(NAVY);
        rounded(c, 10, y, 470, y + height, 11);
      } else if (!group && i > 0 && i != selected + 1) {
        fill(c, 0x30152247, 70, y, 453, y + 1);
      }
      y += height / 2f;
      boolean heading = kind.equals("heading");
      if (!heading) rowIcon(c, y, label, art, group, i, color);
      if (group) {
        text(c, fit(label, 332, 24), 89, y - 4, 24, color, Paint.Align.LEFT);
        text(c, fit(value, 332, 16), 89, y + 20, 16, focused ? 0xffcdeafb : color, Paint.Align.LEFT);
        chevron(c, 443, y, 1, color);
        continue;
      }
      float left = heading ? 25 : !art.isEmpty() ? 86 : 70;
      float right = 425;
      if (kind.equals("option")) {
        if (!value.isEmpty()) check(c, 444, y, color);
        value = "";
      } else if (kind.equals("toggle")) {
        toggle(c, y, value.equals("On") || value.equals("Yes"), color);
        right = 400;
      } else if (kind.equals("edit")) {
        int pencil = c.save();
        c.translate(444, y);
        c.rotate(45);
        outline(color);
        rounded(c, -2, -8, 2, 6, 1);
        c.restoreToCount(pencil);
        disc(c, 438, y + 6, 1.6f, color);
      } else if (kind.equals("open")) {
        chevron(c, 444, y, 1, color);
      } else right = 452;
      // Preserve long errors and update status by using a second baseline.
      if (!fit(value, 202, 18).equals(value) && !kind.equals("toggle")) {
        text(c, fit(label, right - left, 21), left, y - 4, 21, color, Paint.Align.LEFT);
        text(c, fit(value, right - left, 17), left, y + 19, 17, color, Paint.Align.LEFT);
        continue;
      }
      String detail = fit(value, 202, 18);
      float available = right - left - (detail.isEmpty() ? 0 : p.measureText(detail) + 12);
      float size = heading ? 17 : 22;
      p.setTextSize(size);
      if (!heading && p.measureText(label) > available)
        size = Math.max(18, size * available / p.measureText(label) - .25f);
      text(c, fit(label, available, size), left, y + 7, size, color, Paint.Align.LEFT);
      text(c, detail, right, y + 6, 18, color, Paint.Align.RIGHT);
    }
    c.restoreToCount(save);
  }

  private void meter(Canvas c, float top, int value, int max) {
    for (int i = 0; i < 20; i++) {
      int x = 44 + i * 20;
      p.setColor(max < 0 || i * 5 < max ? 0x30152247 : 0x15152247);
      rounded(c, x, top, x + 15, top + 46, 3);
      float fraction = Math.min(1, (value - i * 5) / 5f);
      if (fraction > 0) {
        p.setColor(NAVY);
        rounded(c, x, top, x + 15 * fraction, top + 46, 3);
      }
    }
    if (max < 0) return;
    float marker = 41.5f + 4 * max;
    text(c, "Max", marker, top - 17, 17, NAVY, Paint.Align.CENTER);
    line(c, marker, top - 6, marker, top + 49, NAVY, 3);
    workPath.reset();
    workPath.moveTo(marker - 7, top - 10);
    workPath.lineTo(marker + 7, top - 10);
    workPath.lineTo(marker, top - 2);
    workPath.close();
    c.drawPath(workPath, p);
  }

  private void settings(Canvas c) {
    if (player.adjusting) {
      int level = player.settings.level();
      text(c, level + "%", 240, 170, 72, NAVY, Paint.Align.CENTER);
      meter(c, 216, level, -1);
    } else settingsList(c, false);
  }

  private void connectionBadge(Canvas c, float x, float y, String status) {
    boolean connected = status.equals("Plugged") || status.equals("Connected") || status.equals("On");
    boolean disconnected = status.equals("Unplugged") || status.equals("Disconnected") || status.equals("Off");
    disc(c, x, y, 13, NAVY);
    disc(c, x, y, 10.5f, connected ? 0xff008768 : disconnected ? DISCONNECTED : CREAM);
    if (connected) check(c, x, y, Color.WHITE);
    else if (disconnected) {
      line(c, x - 4, y - 4, x + 4, y + 4, Color.WHITE, 3);
      line(c, x - 4, y + 4, x + 4, y - 4, Color.WHITE, 3);
    } else text(c, "?", x, y + 6, 16, NAVY, Paint.Align.CENTER);
  }

  private void diagnostics(Canvas c) {
    String selected = player.routes.selected();
    String name = selected.isEmpty() ? "No output" : player.selector.label(selected);
    text(c, fit(name, 436, 31), 240, 100, 31, NAVY, Paint.Align.CENTER);
    meter(c, 153, player.listeningVolume(), player.maxVolume);
    p.setColor(NAVY);
    rounded(c, 63, 218, 103, 266, 20);
    p.setColor(0xff3456cd);
    rounded(c, 66, 221, 100, 263, 17);
    bluetoothGlyph(c, 83, 242, Color.WHITE);
    connectionBadge(c, 106, 255, player.bluetoothAudio);
    text(c, "Bluetooth", 128, 249, 19, NAVY, Paint.Align.LEFT);
    outputPicture(c, "aux", 279, 242, 55);
    connectionBadge(c, 303, 255, player.jack);
    text(c, "AUX cable", 325, 249, 19, NAVY, Paint.Align.LEFT);
    String hint = fit(player.testHint(), 400, 20);
    float width = Math.max(75, p.measureText(hint) / 2 + 22);
    p.setColor(NAVY);
    rounded(c, 240 - width, 284, 240 + width, 331, 11);
    text(c, hint, 240, 314, 20, Color.WHITE, Paint.Align.CENTER);
  }

  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    int save = canvas.save();
    canvas.scale(getWidth() / 480f, getHeight() / 360f);
    if (player.selector.visible()) {
      canvas.drawColor(CREAM);
      header(canvas, NAVY, null);
      outputSelector(canvas);
      canvas.restoreToCount(save);
      return;
    }
    boolean warningOverlay = !splash && player.screen == Player.PLAYBACK
        && player.batteryWarningVisible && batteryOverlayUntil > SystemClock.uptimeMillis();
    boolean blocked = !splash && player.screen == Player.PLAYBACK && player.headphonesRequired;
    canvas.drawColor(splash ? YELLOW : warningOverlay ? CORAL : background());
    if (splash) {
      if (startupArt != null && Profile.CASSETTE) {
        // The blank label slopes upward by 3.5 degrees in the 4:3 artwork.
        workRect.set(32, 24, 448, 336);
        bitmap(canvas, startupArt, null, workRect);
        int label = canvas.save();
        canvas.translate(230, 129);
        canvas.rotate(-3.5f);
        p.setTypeface(heavy);
        p.setTextSize(54);
        float size = 54 * Math.min(1f, 274 / p.measureText(Profile.NAME));
        text(canvas, Profile.NAME, 0, size * .33f, size, NAVY, Paint.Align.CENTER);
        canvas.restoreToCount(label);
      } else {
        if (startupArt != null) {
          float scale = Math.min(320f / startupArt.getWidth(), 240f / startupArt.getHeight());
          float w = startupArt.getWidth() * scale / 2, h = startupArt.getHeight() * scale / 2;
          workRect.set(240 - w, 145 - h, 240 + w, 145 + h);
          bitmap(canvas, startupArt, null, workRect);
        }
        ownerText(canvas, 240, 331, 68, 440, NAVY, Paint.Align.CENTER);
      }
    } else {
      String count = null;
      if (!blocked && !warningOverlay && player.screen == Player.PLAYBACK && player.active != null && player.active.tracks != null)
        count = (player.track + 1) + " / " + player.active.tracks.size();
      header(canvas, warningOverlay ? NAVY : ink(), count);
      int body = canvas.save();
      if (screenMotion && !warningOverlay && !blocked) {
        float t = animationRemaining();
        canvas.translate(direction * t * 45, 0);
      }
      if (warningOverlay) {
        batteryWarning(canvas);
        scheduleRedraw(batteryOverlayUntil - SystemClock.uptimeMillis());
      } else if (blocked) blockedScreen(canvas);
      else if (player.screen == Player.HOME) home(canvas);
      else if (player.screen == Player.SHELF) shelf(canvas);
      else if (player.screen == Player.PLAYBACK) playback(canvas);
      else if (player.screen == Player.DETAIL) detail(canvas);
      else if (player.screen == Player.SETTINGS && player.diagnostics) diagnostics(canvas);
      else if (player.screen == Player.SETTINGS) settings(canvas);
      else if (player.screen == Player.BLUETOOTH && bluetooth != null) settingsList(canvas, true);
      canvas.restoreToCount(body);

    }
    canvas.restoreToCount(save);
  }
}
